package io.yomzan.app.data.backup

import java.io.*
import java.nio.ByteBuffer
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** Format 1. Each file gets a fresh salt and nonce prefix. Frames bound memory on long histories. */
internal object BackupCipher {
    const val MIN_PASSWORD = 10
    private val magic = "YOMZAN".toByteArray(Charsets.US_ASCII)
    private const val VERSION = 1
    private const val SALT_SIZE = 16
    private const val KEY_BITS = 256
    private const val ITERATIONS = 600_000
    private const val TAG_BITS = 128
    private const val FRAME = 64 * 1024
    private const val IV_SIZE = 12
    private const val MAX_FRAMES = 1_000_000

    private fun derive(password: CharArray, salt: ByteArray): SecretKey {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        return try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            try { SecretKeySpec(bytes, "AES") } finally { bytes.fill(0) }
        } finally {
            spec.clearPassword()
        }
    }

    private class Frames(val key: SecretKey, val salt: ByteArray, val prefix: Long) {
        private var index = 0

        fun process(mode: Int, bytes: ByteArray, offset: Int, length: Int): ByteArray {
            require(index < MAX_FRAMES)
            val iv = ByteBuffer.allocate(IV_SIZE).putLong(prefix).putInt(index++).array()
            return Cipher.getInstance("AES/GCM/NoPadding").run {
                init(mode, key, GCMParameterSpec(TAG_BITS, iv))
                updateAAD(magic)
                updateAAD(byteArrayOf(VERSION.toByte()))
                updateAAD(salt)
                doFinal(bytes, offset, length)
            }
        }
    }

    fun seal(output: OutputStream, password: CharArray, write: (DataOutputStream) -> Unit) {
        require(password.size >= MIN_PASSWORD)
        val random = SecureRandom()
        val salt = ByteArray(SALT_SIZE).also(random::nextBytes)
        val frames = Frames(derive(password, salt), salt, random.nextLong())
        val out = DataOutputStream(output)
        out.write(magic)
        out.writeByte(VERSION)
        out.write(salt)
        out.writeLong(frames.prefix)
        val encrypted = object : OutputStream() {
            override fun write(value: Int) = write(byteArrayOf(value.toByte()), 0, 1)
            override fun write(bytes: ByteArray, off: Int, len: Int) {
                var written = 0
                while (written < len) {
                    val n = minOf(FRAME, len - written)
                    out.writeInt(n)
                    out.write(frames.process(Cipher.ENCRYPT_MODE, bytes, off + written, n))
                    written += n
                }
            }
        }
        val data = DataOutputStream(encrypted.buffered(FRAME))
        write(data)
        data.flush()
        // An authenticated empty frame is mandatory, including at an exact frame boundary.
        out.writeInt(0)
        out.write(frames.process(Cipher.ENCRYPT_MODE, ByteArray(0), 0, 0))
        out.flush()
    }

    fun <T> open(input: InputStream, password: CharArray, read: (DataInputStream) -> T): T {
        val source = DataInputStream(input)
        require(ByteArray(magic.size).also(source::readFully).contentEquals(magic))
        if (source.readUnsignedByte() != VERSION) throw UnsupportedVersion()
        val salt = ByteArray(SALT_SIZE).also(source::readFully)
        val frames = Frames(derive(password, salt), salt, source.readLong())
        val decrypted = object : InputStream() {
            var block = ByteArrayInputStream(ByteArray(0))
            var finished = false
            fun availableBlock(): Boolean {
                if (finished) return false
                if (block.available() != 0) return true
                val length = source.readInt()
                require(length in 0..FRAME)
                val bytes = ByteArray(length + TAG_BITS / Byte.SIZE_BITS).also(source::readFully)
                val plain = frames.process(Cipher.DECRYPT_MODE, bytes, 0, bytes.size)
                require(plain.size == length)
                if (length == 0) {
                    require(source.read() == -1)
                    finished = true
                    return false
                }
                block = ByteArrayInputStream(plain)
                return true
            }
            override fun read(): Int = if (availableBlock()) block.read() else -1
            override fun read(bytes: ByteArray, off: Int, len: Int): Int =
                if (len == 0) 0 else if (availableBlock()) block.read(bytes, off, len) else -1
        }
        val data = DataInputStream(decrypted.buffered())
        val result = read(data)
        require(data.read() == -1)
        return result
    }

    class UnsupportedVersion : IOException()
}
