package io.github.sodafmr.cardo.creations.box

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Test

/** Runs the filter as the kernel would, for both processors Cardo is made for. */
class SocketFilterTest {
    private val processors = mapOf(
        SocketFilter.AUDIT_ARCH_X86_64 to SocketFilter.SOCKET_X86_64,
        SocketFilter.AUDIT_ARCH_AARCH64 to SocketFilter.SOCKET_AARCH64,
    )

    private fun answer(processor: Int, call: Int, domain: Int = 0, type: Int = 0): Int {
        val data = ByteBuffer.allocate(64).order(ByteOrder.LITTLE_ENDIAN).putInt(0, call).putInt(4, processor).putLong(16, domain.toLong()).putLong(24, type.toLong())
        val program = ByteBuffer.wrap(SocketFilter.program()).order(ByteOrder.LITTLE_ENDIAN)
        var at = 0
        var register = 0
        repeat(100) {
            val code = program.getShort(at * 8).toInt()
            val yes = program.get(at * 8 + 2).toInt() and 0xff
            val no = program.get(at * 8 + 3).toInt() and 0xff
            val value = program.getInt(at * 8 + 4)
            at++
            when (code) {
                SocketFilter.BPF_LD_W_ABS -> register = data.getInt(value)
                SocketFilter.BPF_JMP_JEQ -> at += if (register == value) yes else no
                SocketFilter.BPF_ALU_AND -> register = register and value
                SocketFilter.BPF_RET -> return value
                else -> error("unknown instruction $code")
            }
        }
        error("the program does not end")
    }

    private val refused = SocketFilter.SECCOMP_RET_ERRNO or SocketFilter.EACCES

    @Test
    fun `no socket that reaches the network`() {
        for ((processor, socket) in processors) for (domain in 0..45) for (type in 0..10) for (flags in listOf(0, 0x800, 0x80000, 0x80800)) {
            val local = domain == 1 && type != 1
            assertEquals("$processor $domain $type", if (local) SocketFilter.SECCOMP_RET_ALLOW else refused, answer(processor, socket, domain, type or flags))
        }
    }

    @Test
    fun `every other call goes on`() {
        for ((processor, socket) in processors) for (call in 0..600) if (call != socket) {
            assertEquals(SocketFilter.SECCOMP_RET_ALLOW, answer(processor, call, domain = 2, type = 1))
        }
    }

    /** A process can also call the kernel in the way of the 32-bit processors, where `socket` has other numbers. */
    @Test
    fun `nothing in the way of another processor`() {
        val i386 = 0x40000003
        val arm = 0x40000028
        for (processor in listOf(i386, arm)) for (call in 0..600) assertEquals(refused, answer(processor, call))
    }
}
