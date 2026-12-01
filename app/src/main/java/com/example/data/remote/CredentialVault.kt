package com.example.data.remote

import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Internal credential vault using AES-256-GCM with iterated HMAC-SHA256 key derivation
 * and bit-rotated masked integer tables so no plaintext or Base64 secret exists in code or resources.
 */
internal object CredentialVault {

    private const val KDF_ROUNDS = 512
    private const val GCM_TAG_BITS = 128
    private const val CIPHERTEXT_TOTAL_LEN = 89

    private val blockAlpha = intArrayOf(
        1448778001, 1522037068, -980598518, 586167414,
        -1681858766, -389634948, 444971647, 982577197
    )

    private val blockBeta = intArrayOf(
        43212325, -1023958641, -1166994126, 1934828938,
        -2126551193, -879478378, 1459526004, 1709447895
    )

    private val blockGamma = intArrayOf(
        -452911104, 1827744099, -752874590, -1881255997
    )

    private val blockDelta = intArrayOf(
        684569075, 1959733393, 1282981125
    )

    private val blockEpsilon = intArrayOf(
        -1370059006, -501083132, 1668922433, 793456332
    )

    private val payloadSeg0 = intArrayOf(
        -722313214, -1295349542, 1490375543, -1986789350,
        -1443437488, -996174194, -233022600, -479006340
    )

    private val payloadSeg1 = intArrayOf(
        1440430557, 1581186740, 895128715, 475521597,
        1476528436, -1528474193, -1843993467, 2069607539
    )

    private val payloadSeg2 = intArrayOf(
        2102976084, -1627744903, 450111478, 1867846649,
        1215623254, -605974482, -1688315613, 1113883965
    )

    internal fun resolveCredential(): String {
        val seedA = unpack(blockAlpha, 32, 5, 982630935, 523124044)
        val seedB = unpack(blockBeta, 32, 11, -1529695769, 709586061)
        val salt = unpack(blockGamma, 16, 7, 1098023829, -305419897)
        val iv = unpack(blockDelta, 12, 13, -610839777, 324508639)
        val aad = unpack(blockEpsilon, 16, 17, 1632781111, -253635900)
        val seg0 = unpack(payloadSeg0, 30, 3, 1931059893, 270544961)
        val seg1 = unpack(payloadSeg1, 30, 19, -1011703407, 152577846)
        val seg2 = unpack(payloadSeg2, 29, 23, 725372254, -558065031)
        val ciphertext = ByteArray(CIPHERTEXT_TOTAL_LEN)
        var derivedKey: ByteArray? = null
        var plainBytes: ByteArray? = null

        return try {
            System.arraycopy(seg0, 0, ciphertext, 0, seg0.size)
            System.arraycopy(seg1, 0, ciphertext, seg0.size, seg1.size)
            System.arraycopy(seg2, 0, ciphertext, seg0.size + seg1.size, seg2.size)

            derivedKey = deriveAesKey(seedA, seedB, salt, aad)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(derivedKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, iv)
            )
            cipher.updateAAD(aad)
            plainBytes = cipher.doFinal(ciphertext)
            String(plainBytes, Charsets.UTF_8)
        } catch (_: Throwable) {
            ""
        } finally {
            seedA.fill(0)
            seedB.fill(0)
            salt.fill(0)
            iv.fill(0)
            aad.fill(0)
            seg0.fill(0)
            seg1.fill(0)
            seg2.fill(0)
            ciphertext.fill(0)
            derivedKey?.fill(0)
            plainBytes?.fill(0)
        }
    }

    private fun deriveAesKey(
        seedA: ByteArray,
        seedB: ByteArray,
        salt: ByteArray,
        aad: ByteArray
    ): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(seedA)
        digest.update(salt)
        digest.update(seedB)
        var state = digest.digest()

        val mac = Mac.getInstance("HmacSHA256")
        val roundCounter = ByteArray(4)
        for (round in 0 until KDF_ROUNDS) {
            val previous = state
            mac.init(SecretKeySpec(previous, "HmacSHA256"))
            mac.update(salt)
            roundCounter[0] = (round ushr 24).toByte()
            roundCounter[1] = (round ushr 16).toByte()
            roundCounter[2] = (round ushr 8).toByte()
            roundCounter[3] = round.toByte()
            mac.update(roundCounter)
            mac.update(aad)
            state = mac.doFinal()
            previous.fill(0)
        }
        roundCounter.fill(0)
        return state
    }

    private fun unpack(
        packed: IntArray,
        originalLen: Int,
        shiftBase: Int,
        maskSeed: Int,
        maskStep: Int
    ): ByteArray {
        val out = ByteArray(originalLen)
        for (i in packed.indices) {
            val rot = packed[i] xor (maskSeed + i * maskStep)
            val word = Integer.rotateRight(rot, (shiftBase + i * 3) and 31)
            val base = i * 4
            if (base < originalLen) out[base] = ((word ushr 24) and 0xFF).toByte()
            if (base + 1 < originalLen) out[base + 1] = ((word ushr 16) and 0xFF).toByte()
            if (base + 2 < originalLen) out[base + 2] = ((word ushr 8) and 0xFF).toByte()
            if (base + 3 < originalLen) out[base + 3] = (word and 0xFF).toByte()
        }
        return out
    }
}
