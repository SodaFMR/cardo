package io.github.sodafmr.cardo.creations.box

import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * The outermost wall of the box, and the only one that does not depend on the browser engine. It asks the kernel to
 * refuse this process every socket that could reach the network, for as long as it lives. The engine opens its sockets
 * in this process, so with it no page, no web feature and no mistake in the settings can connect.
 *
 * It is a seccomp filter (https://docs.kernel.org/userspace-api/seccomp_filter.html). It holds for the thread that
 * installs it and for every thread that one starts later, so it goes in before the engine is loaded. Of the local sockets
 * it refuses the stream ones, because names are looked up through one of them (`/dev/socket/dnsproxyd`).
 */
internal object SocketFilter {
    private var closed = false

    /** Closes the network and tries it. False when this phone does not allow it, and then no page may be opened. */
    fun close(scratch: File): Boolean {
        if (!closed) {
            try {
                install(scratch)
            } catch (_: ErrnoException) {
                return false
            } catch (_: IOException) {
                return false
            }
            closed = isClosed()
        }
        return closed
    }

    /** Tries to open the kinds of socket the filter refuses. */
    fun isClosed(): Boolean = refused(OsConstants.AF_INET, OsConstants.SOCK_DGRAM) && refused(OsConstants.AF_INET, OsConstants.SOCK_STREAM) &&
        refused(OsConstants.AF_INET6, OsConstants.SOCK_DGRAM) && refused(OsConstants.AF_UNIX, OsConstants.SOCK_STREAM)

    private fun refused(domain: Int, type: Int): Boolean = try {
        Os.close(Os.socket(domain, type, 0))
        false
    } catch (e: ErrnoException) {
        e.errno == OsConstants.EACCES
    }

    /**
     * The kernel reads the program from memory by its address. A file mapped into memory has a known address, and what is
     * written to the file afterwards shows there, so the program can hold the address of its own first instruction.
     */
    private fun install(scratch: File) {
        val program = program()
        val file = File.createTempFile("filter", null, scratch)
        try {
            RandomAccessFile(file, "rw").use { access ->
                val size = program.size + HEADER
                access.setLength(size.toLong())
                val address = Os.mmap(0, size.toLong(), OsConstants.PROT_READ, OsConstants.MAP_SHARED, access.fd, 0)
                try {
                    val header = ByteBuffer.allocate(HEADER).order(ByteOrder.nativeOrder())
                    header.putShort(0, (program.size / INSTRUCTION).toShort()).putLong(8, address)
                    access.write(program)
                    access.write(header.array())
                    Os.prctl(PR_SET_NO_NEW_PRIVS, 1, 0, 0, 0)
                    Os.prctl(PR_SET_SECCOMP, SECCOMP_MODE_FILTER, address + program.size, 0, 0)
                } finally {
                    Os.munmap(address, size.toLong())
                }
            }
        } finally {
            file.delete()
        }
    }

    /** The filter, as the kernel takes it: 8 bytes for each instruction. */
    internal fun program(): ByteArray {
        val allow = 12
        val refuse = 13
        val instructions = listOf(
            // Which processor the call is for, and with it the number of `socket`. Cardo is made for these two, so a call for
            // another one is never its own.
            load(ARCH),
            unless(AUDIT_ARCH_X86_64, at = 1, otherwise = 4),
            load(CALL),
            jump(SOCKET_X86_64, at = 3, same = 7, other = allow),
            unless(AUDIT_ARCH_AARCH64, at = 4, otherwise = refuse),
            load(CALL),
            jump(SOCKET_AARCH64, at = 6, same = 7, other = allow),
            // A socket: only the local ones, and of those not the stream ones.
            load(DOMAIN),
            jump(AF_UNIX, at = 8, same = 9, other = refuse),
            load(TYPE),
            Instruction(BPF_ALU_AND, 0, 0, SOCK_TYPE_MASK),
            jump(SOCK_STREAM, at = 11, same = refuse, other = allow),
            Instruction(BPF_RET, 0, 0, SECCOMP_RET_ALLOW),
            Instruction(BPF_RET, 0, 0, SECCOMP_RET_ERRNO or EACCES),
        )
        val bytes = ByteBuffer.allocate(instructions.size * INSTRUCTION).order(ByteOrder.LITTLE_ENDIAN)
        for (it in instructions) bytes.putShort(it.code.toShort()).put(it.yes.toByte()).put(it.no.toByte()).putInt(it.value)
        return bytes.array()
    }

    private class Instruction(val code: Int, val yes: Int, val no: Int, val value: Int)

    private fun load(offset: Int) = Instruction(BPF_LD_W_ABS, 0, 0, offset)

    private fun jump(value: Int, at: Int, same: Int, other: Int) = Instruction(BPF_JMP_JEQ, same - at - 1, other - at - 1, value)

    private fun unless(value: Int, at: Int, otherwise: Int) = jump(value, at, same = at + 1, other = otherwise)

    private const val INSTRUCTION = 8
    private const val HEADER = 16

    // linux/prctl.h, linux/seccomp.h, linux/audit.h, linux/bpf_common.h and the tables of system calls.
    private const val PR_SET_NO_NEW_PRIVS = 38
    private const val PR_SET_SECCOMP = 22
    private const val SECCOMP_MODE_FILTER = 2L
    internal const val SECCOMP_RET_ALLOW = 0x7fff0000
    internal const val SECCOMP_RET_ERRNO = 0x00050000
    internal const val AUDIT_ARCH_X86_64 = 0xC000003E.toInt()
    internal const val AUDIT_ARCH_AARCH64 = 0xC00000B7.toInt()
    internal const val SOCKET_X86_64 = 41
    internal const val SOCKET_AARCH64 = 198
    internal const val EACCES = 13
    private const val AF_UNIX = 1
    private const val SOCK_STREAM = 1

    /** SOCK_NONBLOCK and SOCK_CLOEXEC travel in the same number as the type. */
    private const val SOCK_TYPE_MASK = 0xf

    // Where `struct seccomp_data` keeps them. The arguments take 8 bytes each and the low half comes first.
    private const val CALL = 0
    private const val ARCH = 4
    private const val DOMAIN = 16
    private const val TYPE = 24

    internal const val BPF_LD_W_ABS = 0x20
    internal const val BPF_JMP_JEQ = 0x15
    internal const val BPF_ALU_AND = 0x54
    internal const val BPF_RET = 0x06
}
