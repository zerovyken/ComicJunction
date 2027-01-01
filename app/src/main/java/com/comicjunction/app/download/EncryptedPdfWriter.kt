package com.comicjunction.app.download

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Minimal, dependency-free PDF 1.6 writer with ISO 32000-1 Standard Security Handler
 * encryption (`V=4`, `R=4`, 128-bit AES-CBC `/AESV2`).
 *
 * Streams each JPEG page directly to the output stream using `/DCTDecode` so memory stays low
 * even on long chapters, while encrypting all streams and metadata strings with a per-object
 * derived key and restricting print/copy/modify/extract/assemble permissions (`P = -3904`).
 */
internal class EncryptedPdfWriter(
    private val output: OutputStream,
    userPassword: String,
    private val title: String,
    private val author: String = "ComicJunction",
    private val producer: String = "ComicJunction"
) {
    private val random = SecureRandom()
    private val offsets = ArrayList<Long>()
    private val pageObjNums = ArrayList<Int>()
    private var bytesWritten = 0L

    // Reserve fixed object numbers for header structures
    private val catalogObjNum = 1
    private val pagesObjNum = 2
    private val infoObjNum = 3
    private val encryptObjNum = 4
    private var nextObjNum = 5

    // ISO 32000-1 Standard Security Handler state (V=4, R=4, AES-128)
    private val fileId: ByteArray = ByteArray(16).also { random.nextBytes(it) }
    private val permissions: Int = -3904 // 0xFFFFF0C0: disallow print, modify, copy, annot, extract, assemble
    private val ownerKey: ByteArray
    private val fileEncryptionKey: ByteArray
    private val userKey: ByteArray

    init {
        val ownerPassword = ByteArray(32).also { random.nextBytes(it) }
        val userPwdBytes = userPassword.toByteArray(Charsets.ISO_8859_1)

        // Algorithm 3: Compute Owner (O) entry for R=4 (128-bit)
        val ownerHashKey = md5Repeat50(padPassword(ownerPassword))
        var ownerEnc = rc4(ownerHashKey, padPassword(userPwdBytes))
        for (i in 1..19) {
            val tweaked = ByteArray(ownerHashKey.size) { idx -> (ownerHashKey[idx].toInt() xor i).toByte() }
            ownerEnc = rc4(tweaked, ownerEnc)
        }
        ownerKey = ownerEnc

        // Algorithm 2: Compute File Encryption Key for R=4 (EncryptMetadata = true)
        val md = MessageDigest.getInstance("MD5")
        md.update(padPassword(userPwdBytes))
        md.update(ownerKey)
        md.update(intToLeBytes(permissions))
        md.update(fileId)
        fileEncryptionKey = md5Repeat50Digest(md.digest())

        // Algorithm 5: Compute User (U) entry for R=4
        val mdUser = MessageDigest.getInstance("MD5")
        mdUser.update(PADDING)
        mdUser.update(fileId)
        var userEnc = rc4(fileEncryptionKey, mdUser.digest())
        for (i in 1..19) {
            val tweaked = ByteArray(fileEncryptionKey.size) { idx -> (fileEncryptionKey[idx].toInt() xor i).toByte() }
            userEnc = rc4(tweaked, userEnc)
        }
        val arbitraryPad = ByteArray(16).also { random.nextBytes(it) }
        userKey = userEnc + arbitraryPad

        // PDF header with binary comment marker
        writeAscii("%PDF-1.6\n")
        writeRaw(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))

        // Reserve slots 0..4 (index 0 is free object 0)
        offsets.add(0L) // obj 0
        offsets.add(0L) // obj 1 (catalog)
        offsets.add(0L) // obj 2 (pages)
        offsets.add(0L) // obj 3 (info)
        offsets.add(0L) // obj 4 (encrypt)
    }

    fun addJpegPage(
        jpegBytes: ByteArray,
        pixelWidth: Int,
        pixelHeight: Int,
        pageWidthPt: Int,
        pageHeightPt: Int
    ) {
        val imageObjNum = allocObj()
        val contentObjNum = allocObj()
        val pageObjNum = allocObj()
        pageObjNums.add(pageObjNum)

        // Image XObject stream (JPEG DCTDecode encrypted with per-object AES-128)
        val encImage = encryptForObject(jpegBytes, imageObjNum, 0)
        beginObject(imageObjNum)
        writeAscii(
            "<< /Type /XObject /Subtype /Image /Width $pixelWidth /Height $pixelHeight " +
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${encImage.size} >>\n" +
                "stream\n"
        )
        writeRaw(encImage)
        writeAscii("\nendstream\nendobj\n")

        // Page content stream drawing the image full-bleed
        val contentPlain = "q $pageWidthPt 0 0 $pageHeightPt 0 0 cm /Im0 Do Q\n"
            .toByteArray(Charsets.ISO_8859_1)
        val encContent = encryptForObject(contentPlain, contentObjNum, 0)
        beginObject(contentObjNum)
        writeAscii("<< /Length ${encContent.size} >>\nstream\n")
        writeRaw(encContent)
        writeAscii("\nendstream\nendobj\n")

        // Page dictionary
        beginObject(pageObjNum)
        writeAscii(
            "<< /Type /Page /Parent $pagesObjNum 0 R " +
                "/MediaBox [0 0 $pageWidthPt $pageHeightPt] " +
                "/Resources << /XObject << /Im0 $imageObjNum 0 R >> >> " +
                "/Contents $contentObjNum 0 R >>\nendobj\n"
        )
    }

    fun finish() {
        // Catalog (obj 1)
        beginObject(catalogObjNum)
        writeAscii("<< /Type /Catalog /Pages $pagesObjNum 0 R >>\nendobj\n")

        // Pages tree (obj 2)
        val kids = pageObjNums.joinToString(" ") { "$it 0 R" }
        beginObject(pagesObjNum)
        writeAscii("<< /Type /Pages /Kids [$kids] /Count ${pageObjNums.size} >>\nendobj\n")

        // Info dictionary (obj 3) — strings encrypted under obj 3
        val encTitle = toHex(encryptForObject(toPdfDocBytes(title), infoObjNum, 0))
        val encAuthor = toHex(encryptForObject(toPdfDocBytes(author), infoObjNum, 0))
        val encProducer = toHex(encryptForObject(toPdfDocBytes(producer), infoObjNum, 0))
        beginObject(infoObjNum)
        writeAscii(
            "<< /Title <$encTitle> /Author <$encAuthor> /Creator <$encProducer> /Producer <$encProducer> >>\nendobj\n"
        )

        // Encrypt dictionary (obj 4) — MUST remain unencrypted
        beginObject(encryptObjNum)
        writeAscii(
            "<< /Filter /Standard /V 4 /R 4 /Length 128 /P $permissions " +
                "/O <${toHex(ownerKey)}> /U <${toHex(userKey)}> " +
                "/CF << /StdCF << /CFM /AESV2 /AuthEvent /DocOpen /Length 16 >> >> " +
                "/StmF /StdCF /StrF /StdCF /EncryptMetadata true >>\nendobj\n"
        )

        // Cross-reference table
        val xrefOffset = bytesWritten
        val totalObjs = offsets.size
        writeAscii("xref\n0 $totalObjs\n")
        writeAscii("0000000000 65535 f \n")
        for (objNum in 1 until totalObjs) {
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offsets[objNum]))
        }

        val idHex = toHex(fileId)
        writeAscii(
            "trailer\n" +
                "<< /Size $totalObjs /Root $catalogObjNum 0 R /Info $infoObjNum 0 R " +
                "/Encrypt $encryptObjNum 0 R /ID [<$idHex> <$idHex>] >>\n" +
                "startxref\n$xrefOffset\n%%EOF\n"
        )
        output.flush()
    }

    fun getBytesWritten(): Long = bytesWritten

    private fun allocObj(): Int {
        val id = nextObjNum++
        offsets.add(0L)
        return id
    }

    private fun beginObject(objNum: Int) {
        offsets[objNum] = bytesWritten
        writeAscii("$objNum 0 obj\n")
    }

    private fun writeAscii(text: String) {
        writeRaw(text.toByteArray(Charsets.ISO_8859_1))
    }

    private fun writeRaw(bytes: ByteArray) {
        output.write(bytes)
        bytesWritten += bytes.size
    }

    private fun encryptForObject(plain: ByteArray, objNum: Int, genNum: Int): ByteArray {
        val md = MessageDigest.getInstance("MD5")
        md.update(fileEncryptionKey)
        md.update(
            byteArrayOf(
                (objNum and 0xFF).toByte(),
                ((objNum shr 8) and 0xFF).toByte(),
                ((objNum shr 16) and 0xFF).toByte(),
                (genNum and 0xFF).toByte(),
                ((genNum shr 8) and 0xFF).toByte()
            )
        )
        md.update(AES_SALT)
        val objKey = md.digest().copyOf(16)
        val iv = ByteArray(16).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(objKey, "AES"), IvParameterSpec(iv))
        val encrypted = cipher.doFinal(plain)
        return ByteArrayOutputStream(iv.size + encrypted.size).apply {
            write(iv)
            write(encrypted)
        }.toByteArray()
    }

    private fun toPdfDocBytes(text: String): ByteArray {
        // Use UTF-16BE with BOM when non-ASCII characters are present
        val isAscii = text.all { it.code in 0x20..0x7E }
        return if (isAscii) {
            text.toByteArray(Charsets.ISO_8859_1)
        } else {
            val utf16 = text.toByteArray(Charsets.UTF_16BE)
            byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + utf16
        }
    }

    companion object {
        private val AES_SALT = byteArrayOf(0x73, 0x41, 0x6C, 0x54) // "sAlT"
        private val PADDING = byteArrayOf(
            0x28, 0xBF.toByte(), 0x4E, 0x5E, 0x4E, 0x75, 0x8A.toByte(), 0x41,
            0x64, 0x00, 0x4E, 0x56, 0xFF.toByte(), 0xFA.toByte(), 0x01, 0x08,
            0x2E, 0x2E, 0x00, 0xB6.toByte(), 0xD0.toByte(), 0x68, 0x3E, 0x80.toByte(),
            0x2F, 0x0C, 0xA9.toByte(), 0xFE.toByte(), 0x64, 0x53, 0x69, 0x7A
        )

        private fun padPassword(input: ByteArray): ByteArray {
            val out = ByteArray(32)
            val copyLen = minOf(input.size, 32)
            System.arraycopy(input, 0, out, 0, copyLen)
            if (copyLen < 32) {
                System.arraycopy(PADDING, 0, out, copyLen, 32 - copyLen)
            }
            return out
        }

        private fun md5Repeat50(input: ByteArray): ByteArray {
            return md5Repeat50Digest(MessageDigest.getInstance("MD5").digest(input))
        }

        private fun md5Repeat50Digest(initial: ByteArray): ByteArray {
            val md = MessageDigest.getInstance("MD5")
            var digest = initial
            repeat(50) {
                md.reset()
                digest = md.digest(digest)
            }
            return digest.copyOf(16)
        }

        private fun intToLeBytes(value: Int): ByteArray = byteArrayOf(
            (value and 0xFF).toByte(),
            ((value shr 8) and 0xFF).toByte(),
            ((value shr 16) and 0xFF).toByte(),
            ((value shr 24) and 0xFF).toByte()
        )

        private fun rc4(key: ByteArray, data: ByteArray): ByteArray {
            val s = IntArray(256) { it }
            var j = 0
            for (i in 0..255) {
                j = (j + s[i] + (key[i % key.size].toInt() and 0xFF)) and 0xFF
                val tmp = s[i]
                s[i] = s[j]
                s[j] = tmp
            }
            val out = ByteArray(data.size)
            var i = 0
            j = 0
            for (k in data.indices) {
                i = (i + 1) and 0xFF
                j = (j + s[i]) and 0xFF
                val tmp = s[i]
                s[i] = s[j]
                s[j] = tmp
                val t = (s[i] + s[j]) and 0xFF
                out[k] = (data[k].toInt() xor s[t]).toByte()
            }
            return out
        }

        private fun toHex(bytes: ByteArray): String {
            val hexChars = "0123456789ABCDEF"
            val out = CharArray(bytes.size * 2)
            for (i in bytes.indices) {
                val v = bytes[i].toInt() and 0xFF
                out[i * 2] = hexChars[v ushr 4]
                out[i * 2 + 1] = hexChars[v and 0x0F]
            }
            return String(out)
        }
    }
}
