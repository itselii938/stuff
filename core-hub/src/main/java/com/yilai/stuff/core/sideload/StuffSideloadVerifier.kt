package com.yilai.stuff.core.sideload

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

object StuffSideloadVerifier {

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                md.update(buf, 0, read)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifyEd25519(
        payload: ByteArray,
        signatureBase64: String,
        publicKeyBase64: String
    ): Boolean {
        if (signatureBase64.isBlank() || publicKeyBase64.isBlank()) return false
        return runCatching {
            val sigBytes = Base64.getDecoder().decode(signatureBase64)
            val keyBytes = Base64.getDecoder().decode(publicKeyBase64)
            val pubKey = KeyFactory.getInstance("Ed25519")
                .generatePublic(X509EncodedKeySpec(keyBytes))
            val sig = Signature.getInstance("Ed25519")
            sig.initVerify(pubKey)
            sig.update(payload)
            sig.verify(sigBytes)
        }.getOrDefault(false)
    }

    fun installedApkCertSha256(context: Context, packageName: String): String? {
        return runCatching {
            val pm = context.packageManager
            val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
            val signers = pkgInfo.signingInfo?.apkContentsSigners ?: return null
            val first = signers.firstOrNull() ?: return null
            sha256Hex(first.toByteArray())
        }.getOrNull()
    }
}
