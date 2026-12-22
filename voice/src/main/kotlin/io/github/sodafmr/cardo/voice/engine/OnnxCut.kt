package io.github.sodafmr.cardo.voice.engine

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Cuts an ONNX model in two: the nodes whose name starts with a prefix and all that follow them, and the ones before. The values that
 * go from one half to the other become outputs of the first and inputs of the second. All of them must be floats.
 *
 * It copies the fields of the file (protocol buffers, https://github.com/onnx/onnx/blob/main/onnx/onnx.proto) without reading weights.
 */
internal object OnnxCut {
    /** A field of a message: [start] is where its tag is, and [from] until [to] is what it holds. */
    private class Field(val number: Int, val start: Int, val from: Int, val to: Int)

    private class Node(val name: String, val inputs: List<String>, val outputs: List<String>)

    fun cut(model: ByteBuffer, prefix: String): Pair<ByteBuffer, ByteBuffer> {
        val top = fields(model, 0, model.limit())
        val graph = top.single { it.number == MODEL_GRAPH }
        val parts = fields(model, graph.from, graph.to)
        val nodes = parts.filter { it.number == GRAPH_NODE }.associateWith { node(model, it) }

        val named = nodes.values.filter { it.name.startsWith(prefix) }.toSet()
        require(named.isNotEmpty()) { "No node starts with $prefix" }
        val audio = named.flatMapTo(HashSet()) { it.outputs }
        val second = named + nodes.values.filter { node -> node.inputs.any { it in audio } }
        val first = nodes.values - second
        val before = first.flatMapTo(HashSet()) { it.outputs }
        val shared = second.flatMap { it.inputs }.distinct().filter { it in before }

        fun half(kept: Collection<Node>, replaced: Int): ByteBuffer {
            val mine = kept.toSet()
            val used = kept.flatMapTo(HashSet()) { it.inputs }
            val fields = parts.filter {
                when (it.number) {
                    GRAPH_NODE -> nodes.getValue(it) in mine
                    GRAPH_WEIGHT -> text(model, fields(model, it.from, it.to).last { f -> f.number == WEIGHT_NAME }) in used
                    replaced, GRAPH_VALUE -> false
                    else -> true
                }
            }
            val ends = ByteArrayOutputStream().apply { shared.forEach { write(value(replaced, it)) } }.toByteArray()
            val size = fields.sumOf { it.to - it.start } + ends.size
            val head = bytes(MODEL_GRAPH shl 3 or BYTES) + varint(size)
            val others = top.filter { it !== graph }
            return ByteBuffer.allocateDirect(others.sumOf { it.to - it.start } + head.size + size).order(ByteOrder.nativeOrder()).apply {
                others.forEach { put(slice(model, it.start, it.to)) }
                put(head)
                fields.forEach { put(slice(model, it.start, it.to)) }
                put(ends)
                flip()
            }
        }
        return half(first, GRAPH_OUTPUT) to half(second, GRAPH_INPUT)
    }

    private fun node(model: ByteBuffer, at: Field): Node {
        val fields = fields(model, at.from, at.to)
        fun texts(number: Int) = fields.filter { it.number == number }.map { text(model, it) }.filter { it.isNotEmpty() }
        return Node(texts(NODE_NAME).firstOrNull().orEmpty(), texts(NODE_INPUT), texts(NODE_OUTPUT))
    }

    private fun fields(model: ByteBuffer, from: Int, to: Int): List<Field> {
        val out = ArrayList<Field>()
        var at = from
        fun number(): Long {
            var value = 0L
            var shift = 0
            while (true) {
                val b = model.get(at++).toInt()
                value = value or ((b and 0x7f).toLong() shl shift)
                if (b >= 0) return value
                shift += 7
                require(shift < 64) { "Not a model" }
            }
        }
        while (at < to) {
            val start = at
            val tag = number().toInt()
            var body = at
            when (tag and 7) {
                0 -> number()
                1 -> at += 8
                BYTES -> {
                    val length = number()
                    body = at
                    require(length in 0..(to - at)) { "Not a model" }
                    at += length.toInt()
                }
                5 -> at += 4
                else -> throw IllegalArgumentException("Not a model")
            }
            out += Field(tag ushr 3, start, body, at)
        }
        return out
    }

    private fun slice(model: ByteBuffer, from: Int, to: Int): ByteBuffer = model.duplicate().apply {
        limit(to)
        position(from)
    }

    private fun text(model: ByteBuffer, at: Field) = Charsets.UTF_8.decode(slice(model, at.from, at.to)).toString()

    /** An input or output of the graph: a name and the type "tensor of floats". */
    private fun value(number: Int, name: String): ByteArray {
        val text = name.toByteArray()
        val body = bytes(0x0a) + varint(text.size) + text + bytes(0x12, 4, 0x0a, 2, 8, 1)
        return bytes(number shl 3 or BYTES) + varint(body.size) + body
    }

    private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    private fun varint(value: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var left = value
        while (left > 0x7f) {
            out.write(left and 0x7f or 0x80)
            left = left ushr 7
        }
        out.write(left)
        return out.toByteArray()
    }

    private const val BYTES = 2
    private const val MODEL_GRAPH = 7
    private const val GRAPH_NODE = 1
    private const val GRAPH_WEIGHT = 5
    private const val GRAPH_INPUT = 11
    private const val GRAPH_OUTPUT = 12
    private const val GRAPH_VALUE = 13
    private const val NODE_INPUT = 1
    private const val NODE_OUTPUT = 2
    private const val NODE_NAME = 3
    private const val WEIGHT_NAME = 8
}
