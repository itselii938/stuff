package com.yilai.stuff.vault

import android.net.Uri
import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

data class TotpAccount(
    val id: String,
    val issuer: String,
    val accountName: String,
    val secretBase32: String,
    val digits: Int = 6,
    val periodSec: Int = 30,
    val algorithm: String = "SHA1"
)

object TotpEngine {

    fun generateCode(
        secretBase32: String,
        timeMillis: Long = System.currentTimeMillis(),
        digits: Int = 6,
        periodSec: Int = 30,
        algorithm: String = "SHA1"
    ): String {
        require(digits in 6..8) { "TOTP digits must be in 6..8" }
        val key = decodeBase32(secretBase32)
        if (key.isEmpty()) return "0".repeat(digits)
        val counter = (timeMillis / 1000L) / periodSec.coerceAtLeast(1)
        val msg = ByteBuffer.allocate(8).putLong(counter).array()
        val hmacAlgo = when (algorithm.uppercase()) {
            "SHA256" -> "HmacSHA256"
            "SHA512" -> "HmacSHA512"
            else -> "HmacSHA1"
        }
        val mac = Mac.getInstance(hmacAlgo)
        mac.init(SecretKeySpec(key, hmacAlgo))
        val hash = mac.doFinal(msg)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val mod = 10.0.pow(digits).toInt()
        val otp = binary % mod
        return otp.toString().padStart(digits, '0')
    }

    fun remainingSeconds(
        timeMillis: Long = System.currentTimeMillis(),
        periodSec: Int = 30
    ): Int {
        val p = periodSec.coerceAtLeast(1)
        val elapsed = ((timeMillis / 1000L) % p).toInt()
        return p - elapsed
    }

    fun parseOtpAuthUri(rawUri: String, id: String): TotpAccount? {
        val uri = runCatching { Uri.parse(rawUri.trim()) }.getOrNull() ?: return null
        if (!uri.scheme.equals("otpauth", ignoreCase = true)) return null
        if (!uri.host.equals("totp", ignoreCase = true)) return null
        val secret = uri.getQueryParameter("secret")?.replace(" ", "")?.uppercase() ?: return null
        if (decodeBase32(secret).isEmpty()) return null
        val path = uri.path?.trimStart('/') ?: ""
        val parts = path.split(":", limit = 2)
        val labelIssuer = if (parts.size == 2) parts[0].trim() else ""
        val account = if (parts.size == 2) parts[1].trim() else path.trim()
        val issuer = uri.getQueryParameter("issuer")?.trim()?.ifEmpty { null }
            ?: labelIssuer.ifEmpty { "Account" }
        val digits = uri.getQueryParameter("digits")?.toIntOrNull()?.takeIf { it in 6..8 } ?: 6
        val period = uri.getQueryParameter("period")?.toIntOrNull()?.takeIf { it in 10..120 } ?: 30
        val algo = uri.getQueryParameter("algorithm")?.uppercase()?.takeIf {
            it in listOf("SHA1", "SHA256", "SHA512")
        } ?: "SHA1"
        return TotpAccount(
            id = id,
            issuer = issuer,
            accountName = account.ifEmpty { issuer },
            secretBase32 = secret,
            digits = digits,
            periodSec = period,
            algorithm = algo
        )
    }

    fun toOtpAuthUri(account: TotpAccount): String {
        val label = if (account.issuer.isNotBlank()) {
            "${Uri.encode(account.issuer)}:${Uri.encode(account.accountName)}"
        } else {
            Uri.encode(account.accountName)
        }
        return "otpauth://totp/$label?secret=${account.secretBase32}" +
            "&issuer=${Uri.encode(account.issuer)}" +
            "&digits=${account.digits}&period=${account.periodSec}&algorithm=${account.algorithm}"
    }

    private val BASE32_REGEX = Regex("^[A-Z2-7]+=*$")

    fun decodeBase32(input: String): ByteArray {
        val normalized = input.uppercase().replace(" ", "").replace("-", "")
        if (normalized.isEmpty() || !BASE32_REGEX.matches(normalized)) return ByteArray(0)
        val firstPad = normalized.indexOf('=')
        if (firstPad >= 0) {
            val padCount = normalized.length - firstPad
            if (padCount !in setOf(1, 3, 4, 6) || normalized.length % 8 != 0) return ByteArray(0)
        }
        val cleaned = normalized.replace("=", "")
        if (cleaned.isEmpty()) return ByteArray(0)
        val out = ArrayList<Byte>(cleaned.length * 5 / 8)
        var buffer = 0
        var bitsLeft = 0
        for (ch in cleaned) {
            val v = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in '2'..'7' -> ch - '2' + 26
                else -> return ByteArray(0)
            }
            buffer = (buffer shl 5) or v
            bitsLeft += 5
            if (bitsLeft >= 8) {
                bitsLeft -= 8
                out.add(((buffer shr bitsLeft) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}
