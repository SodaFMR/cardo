package io.github.sodafmr.cardo.brain

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.net.URLClassLoader
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue

/**
 * Guards the "pure JVM" rule: no `android.*` / `androidx.*` anywhere in `:brain` main code.
 *
 * Two layers. The loader test resolves every class's signatures against a platform-only class loader.
 * That cannot see references inside method bodies (resolved lazily at execution), so the second layer
 * parses each class file's constant pool, where every such reference must appear as a name.
 *
 * Constant-pool rule: a `CONSTANT_Utf8` entry is flagged when it starts with `android/` or `androidx/`
 * (an internal class name, as used by `CONSTANT_Class`) or contains `Landroid/` or `Landroidx/`
 * (a field, method or signature descriptor). A Utf8 entry referenced only by `CONSTANT_String` is a
 * user-facing literal such as "android/foo" in copy, so it is not flagged; a Utf8 that is also used by
 * anything else (a class, a descriptor, an attribute) is.
 */
class NoAndroidTest {
    private val root = "io.github.sodafmr.cardo.brain"

    @Test
    fun `every brain class loads without android classes`() {
        val classNames = brainClassNames()
        assertTrue(classNames.size > 50, "expected to find the brain classes, found ${classNames.size}")

        // Parent is the platform loader, so any android.* reference fails to resolve.
        val loader = URLClassLoader(runtimeClasspath(), ClassLoader.getPlatformClassLoader())
        for (name in classNames) {
            val cls = Class.forName(name, false, loader)
            // Force resolution of signatures and supertypes, not just the class header.
            cls.declaredMethods
            cls.declaredFields
            cls.declaredConstructors
            assertTrue(cls.name.startsWith(root), name)
        }
    }

    @Test
    fun `no brain class constant pool references android`() {
        val files = brainClassFiles()
        assertTrue(files.size > 50, "expected to find the brain classes, found ${files.size}")

        val offenders = files.flatMap { (name, file) ->
            androidReferences(file.readBytes()).map { "$name -> $it" }
        }
        assertTrue(offenders.isEmpty(), "android references in brain classes:\n" + offenders.joinToString("\n"))
    }

    @Test
    fun `scanner flags a class whose superclass is android`() {
        val bytes = classFile {
            val self = classRef("Foo")
            val sup = classRef("android/app/Activity")
            Pair(self, sup)
        }
        assertEquals(listOf("android/app/Activity"), androidReferences(bytes))
    }

    @Test
    fun `scanner flags android descriptors and androidx names`() {
        val bytes = classFile {
            val self = classRef("Foo")
            val sup = classRef("java/lang/Object")
            nameAndType("d", "(Landroid/util/Log;)V")
            classRef("androidx/core/Foo")
            Pair(self, sup)
        }
        assertEquals(listOf("(Landroid/util/Log;)V", "androidx/core/Foo"), androidReferences(bytes))
    }

    @Test
    fun `scanner does not flag android text that is only a string literal`() {
        val bytes = classFile {
            val self = classRef("Foo")
            val sup = classRef("java/lang/Object")
            string("android/foo")
            string("Landroid/util/Log;")
            Pair(self, sup)
        }
        assertEquals(emptyList<String>(), androidReferences(bytes))
    }

    @Test
    fun `scanner steps over long and double constants that take two slots`() {
        val bytes = classFile {
            val self = classRef("Foo")
            long(1L)
            double(2.0)
            val sup = classRef("android/app/Activity")
            Pair(self, sup)
        }
        assertEquals(listOf("android/app/Activity"), androidReferences(bytes))
    }

    private fun runtimeClasspath() =
        System.getProperty("java.class.path").split(File.pathSeparator).map { File(it).toURI().toURL() }.toTypedArray()

    private fun brainClassNames(): List<String> = brainClassFiles().map { it.first }

    /** Every main brain `.class` file (inner, lambda and synthetic classes included) as (class name, file). */
    private fun brainClassFiles(): List<Pair<String, File>> {
        val relative = root.replace('.', '/')
        val found = mutableListOf<Pair<String, File>>()
        for (entry in System.getProperty("java.class.path").split(File.pathSeparator)) {
            val dir = File(entry, relative)
            if (!dir.isDirectory || entry.replace(File.separatorChar, '/').endsWith("/classes/kotlin/test")) continue
            dir.walkTopDown().filter { it.isFile && it.extension == "class" }.forEach {
                found += it.relativeTo(File(entry)).path.removeSuffix(".class").replace(File.separatorChar, '.') to it
            }
        }
        return found
    }

    /** The flagged Utf8 entries of a class file's constant pool, per the rule in the class KDoc. */
    private fun androidReferences(classBytes: ByteArray): List<String> {
        val input = DataInputStream(classBytes.inputStream())
        check(input.readInt() == 0xCAFEBABE.toInt()) { "not a class file" }
        input.readUnsignedShort() // minor
        input.readUnsignedShort() // major
        val count = input.readUnsignedShort()

        val utf8 = sortedMapOf<Int, String>()
        val stringOnly = mutableSetOf<Int>() // Utf8 indices used by CONSTANT_String
        val otherRefs = mutableSetOf<Int>() // Utf8 indices used by class, name-and-type, method type, ...
        var index = 1
        while (index < count) {
            when (val tag = input.readUnsignedByte()) {
                1 -> utf8[index] = input.readUTF()
                3, 4, 9, 10, 11, 17, 18 -> input.skipBytes(4)
                5, 6 -> { input.skipBytes(8); index++ } // Long and Double occupy two slots
                7, 16, 19, 20 -> otherRefs += input.readUnsignedShort() // Class, MethodType, Module, Package
                8 -> stringOnly += input.readUnsignedShort()
                12 -> { otherRefs += input.readUnsignedShort(); otherRefs += input.readUnsignedShort() }
                15 -> input.skipBytes(3)
                else -> error("unknown constant pool tag $tag at slot $index")
            }
            index++
        }

        return utf8.filter { (i, text) ->
            (i !in stringOnly || i in otherRefs) &&
                (text.startsWith("android/") || text.startsWith("androidx/") ||
                    text.contains("Landroid/") || text.contains("Landroidx/"))
        }.values.toList()
    }

    /** Hand-assembles a class file (no members, no attributes); [body] fills the pool and returns (this, super). */
    private fun classFile(body: PoolBuilder.() -> Pair<Int, Int>): ByteArray {
        val pool = PoolBuilder()
        val (self, sup) = pool.body()
        val out = ByteArrayOutputStream()
        DataOutputStream(out).apply {
            writeInt(0xCAFEBABE.toInt())
            writeShort(0)
            writeShort(61)
            writeShort(pool.nextIndex)
            write(pool.bytes())
            writeShort(0x0021)
            writeShort(self)
            writeShort(sup)
            repeat(4) { writeShort(0) } // interfaces, fields, methods, attributes
        }
        return out.toByteArray()
    }

    private class PoolBuilder {
        private val buffer = ByteArrayOutputStream()
        private val out = DataOutputStream(buffer)
        var nextIndex = 1
            private set

        fun bytes(): ByteArray = buffer.toByteArray()

        private fun utf8(text: String): Int {
            out.writeByte(1); out.writeUTF(text)
            return nextIndex++
        }

        fun classRef(name: String): Int {
            val utf = utf8(name)
            out.writeByte(7); out.writeShort(utf)
            return nextIndex++
        }

        fun string(text: String): Int {
            val utf = utf8(text)
            out.writeByte(8); out.writeShort(utf)
            return nextIndex++
        }

        fun nameAndType(name: String, descriptor: String): Int {
            val n = utf8(name)
            val d = utf8(descriptor)
            out.writeByte(12); out.writeShort(n); out.writeShort(d)
            return nextIndex++
        }

        fun long(value: Long) {
            out.writeByte(5); out.writeLong(value)
            nextIndex += 2
        }

        fun double(value: Double) {
            out.writeByte(6); out.writeDouble(value)
            nextIndex += 2
        }
    }
}
