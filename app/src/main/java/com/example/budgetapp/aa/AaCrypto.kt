package com.example.budgetapp.aa

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.EncodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AA 端到端加密（AES-256-GCM）、轻量 PoW、邀请口令链接与二维码编解码工具。
 */
object AaCrypto {

    private const val AES_KEY_BYTES = 32
    private const val GCM_IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private val secureRandom = SecureRandom()

    data class PowProof(val challenge: String, val nonce: String)

    data class InviteInfo(
        val roomId: String,
        val roomToken: String,
        val roomSecret: String,
        val ledgerName: String
    )

    /** 生成 256-bit 随机对称密钥（Base64URL 无填充，适合放在 URL 锚点 #k= 后） */
    fun generateRoomSecret(): String {
        val bytes = ByteArray(AES_KEY_BYTES)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun decodeSecretKey(secretBase64: String): SecretKeySpec {
        val clean = secretBase64.trim()
        val keyBytes = try {
            Base64.decode(clean, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        } catch (_: Throwable) {
            Base64.decode(clean, Base64.DEFAULT)
        }
        require(keyBytes.size == AES_KEY_BYTES) { "Invalid room secret length: ${keyBytes.size}" }
        return SecretKeySpec(keyBytes, "AES")
    }

    /** AES-256-GCM 加密：返回 Base64(12B IV + CiphertextWithTag) */
    fun encrypt(plaintext: String, secretBase64: String): String {
        val key = decodeSecretKey(secretBase64)
        val iv = ByteArray(GCM_IV_BYTES)
        secureRandom.nextBytes(iv)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /** AES-256-GCM 解密 */
    fun decrypt(payloadBase64: String, secretBase64: String): String {
        val key = decodeSecretKey(secretBase64)
        val combined = Base64.decode(payloadBase64.trim(), Base64.DEFAULT)
        require(combined.size > GCM_IV_BYTES) { "Invalid encrypted payload" }
        val iv = combined.copyOfRange(0, GCM_IV_BYTES)
        val cipherBytes = combined.copyOfRange(GCM_IV_BYTES, combined.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plainBytes = cipher.doFinal(cipherBytes)
        return String(plainBytes, StandardCharsets.UTF_8)
    }

    /**
     * 轻量客户端工作量证明（PoW）：在后台线程计算带指定前导十六进制零的 SHA-256 哈希。
     * difficultyHexZeros = 4（16 bits）在手机上耗时约 50~250ms。
     */
    fun computePow(difficultyHexZeros: Int = 4): PowProof {
        val randBytes = ByteArray(8)
        secureRandom.nextBytes(randBytes)
        val randHex = randBytes.joinToString("") { "%02x".format(it) }
        val challenge = "${System.currentTimeMillis()}:$randHex"
        val prefix = "0".repeat(difficultyHexZeros.coerceIn(1, 6))
        val digest = MessageDigest.getInstance("SHA-256")
        var counter = 0L
        while (true) {
            val nonce = counter.toString(36)
            val input = "$challenge:$nonce".toByteArray(StandardCharsets.UTF_8)
            val hash = digest.digest(input)
            if (matchesHexZeroPrefix(hash, prefix.length)) {
                return PowProof(challenge, nonce)
            }
            counter++
        }
    }

    private fun matchesHexZeroPrefix(hash: ByteArray, hexZeros: Int): Boolean {
        val fullBytes = hexZeros / 2
        for (i in 0 until fullBytes) {
            if (hash[i].toInt() != 0) return false
        }
        if (hexZeros % 2 == 1) {
            if ((hash[fullBytes].toInt() and 0xF0) != 0) return false
        }
        return true
    }

    /**
     * 生成一码双用邀请链接：
     * - 配置了同步服务器域名时生成 https://<host>/join?r=...&t=...&n=...#k=...（微信/iOS 扫码直接看 H5，App 粘贴/识码直接加入）
     * - 未提供域名时回落为 budgetapp://join?...
     */
    fun buildInviteLink(
        roomId: String,
        roomToken: String,
        roomSecret: String,
        ledgerName: String,
        serverBaseUrl: String = ""
    ): String {
        val encodedName = URLEncoder.encode(ledgerName.trim().ifEmpty { "AA行程" }, "UTF-8")
        val normalizedBase = AaSyncConfig.normalizeBaseUrl(serverBaseUrl)
        val prefix = if (normalizedBase.isNotEmpty()) "$normalizedBase/join" else "budgetapp://join"
        return "$prefix?r=$roomId&t=$roomToken&n=$encodedName#k=$roomSecret"
    }

    /** 从口令文本、HTTPS 邀请链接或 DeepLink 中解析邀请信息（支持前后带中文文案的粘贴内容） */
    fun parseInviteLink(rawText: String?): InviteInfo? {
        if (rawText.isNullOrBlank()) return null
        val text = rawText.trim()
        val match = Regex("(?:https?://[^\\s]+/join|budgetapp://join)\\?[^\\s]+").find(text) ?: return null
        val uri = try {
            Uri.parse(match.value)
        } catch (_: Throwable) {
            return null
        }
        val roomId = uri.getQueryParameter("r")?.trim().orEmpty()
        val roomToken = uri.getQueryParameter("t")?.trim().orEmpty()
        val nameRaw = uri.getQueryParameter("n")?.trim().orEmpty()
        val fragment = uri.fragment?.trim().orEmpty()
        val roomSecret = when {
            fragment.startsWith("k=") -> fragment.removePrefix("k=").substringBefore("&").trim()
            fragment.contains("k=") -> fragment.substringAfter("k=").substringBefore("&").trim()
            else -> ""
        }
        if (roomId.isEmpty() || roomToken.isEmpty() || roomSecret.isEmpty()) {
            return null
        }
        // 验证密钥长度合法
        try {
            decodeSecretKey(roomSecret)
        } catch (_: Throwable) {
            return null
        }
        val decodedName = try {
            if (nameRaw.isNotEmpty()) URLDecoder.decode(nameRaw, "UTF-8") else "AA行程"
        } catch (_: Throwable) {
            nameRaw.ifEmpty { "AA行程" }
        }.take(4).ifBlank { "AA行程" }

        return InviteInfo(
            roomId = roomId,
            roomToken = roomToken,
            roomSecret = roomSecret,
            ledgerName = decodedName
        )
    }

    /** 生成二维码 Bitmap */
    fun generateQrBitmap(content: String, sizePx: Int = 560): Bitmap? {
        return try {
            val hints = mapOf(
                EncodeHintType.CHARACTER_SET to "UTF-8",
                EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
                EncodeHintType.MARGIN to 1
            )
            val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
            val pixels = IntArray(sizePx * sizePx)
            for (y in 0 until sizePx) {
                val offset = y * sizePx
                for (x in 0 until sizePx) {
                    pixels[offset + x] = if (matrix.get(x, y)) Color.BLACK else Color.WHITE
                }
            }
            Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888).apply {
                setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
            }
        } catch (_: Throwable) {
            null
        }
    }

    /** 从相册图片 Bitmap 解码二维码内容 */
    fun decodeQrFromBitmap(bitmap: Bitmap): String? {
        return try {
            val maxDim = 1024
            val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
                val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
                Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * ratio).toInt().coerceAtLeast(1),
                    (bitmap.height * ratio).toInt().coerceAtLeast(1),
                    true
                )
            } else {
                bitmap
            }
            val w = scaled.width
            val h = scaled.height
            val pixels = IntArray(w * h)
            scaled.getPixels(pixels, 0, w, 0, 0, w, h)
            val source = RGBLuminanceSource(w, h, pixels)
            val binaryBitmap = BinaryBitmap(HybridBinarizer(source))
            MultiFormatReader().decode(binaryBitmap).text
        } catch (_: Throwable) {
            null
        }
    }
}
