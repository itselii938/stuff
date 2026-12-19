package com.eli.appstore

import com.eli.appstore.domain.VerifiedCatalogVerifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class VerifiedCatalogVerifierTest {

    private fun generateEd25519(): KeyPair =
        KeyPairGenerator.getInstance("Ed25519").generateKeyPair()

    private fun spkiB64(kp: KeyPair): String =
        Base64.getEncoder().encodeToString(kp.public.encoded)

    private fun signB64(kp: KeyPair, bytes: ByteArray): String {
        val sig = Signature.getInstance("Ed25519")
        sig.initSign(kp.private)
        sig.update(bytes)
        return Base64.getEncoder().encodeToString(sig.sign())
    }

    private fun buildZip(manifestJson: String, indexHtml: String = "<html></html>"): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifestJson.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
            zos.putNextEntry(ZipEntry("index.html"))
            zos.write(indexHtml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()
        }
        return baos.toByteArray()
    }

    private fun buildSignedEnvelope(
        rootKp: KeyPair,
        devId: String,
        devKp: KeyPair?,
        appId: String,
        zipBytes: ByteArray,
        overrideSha: String? = null,
        overrideDevSig: String? = null
    ): String {
        val sha = overrideSha ?: VerifiedCatalogVerifier.sha256Hex(zipBytes)
        val devSig = overrideDevSig ?: if (devKp != null) signB64(devKp, zipBytes) else "invalid"
        val devsJson = if (devKp != null) {
            "[{\"id\":\"$devId\",\"displayName\":\"Acme Studio\",\"publicKey\":\"${spkiB64(devKp)}\"}]"
        } else {
            "[]"
        }
        val catalogJson = "{\"schemaVersion\":1,\"generatedAt\":\"2026-12-19T00:00:00Z\",\"developers\":$devsJson,\"apps\":[{\"id\":\"$appId\",\"name\":\"Sample\",\"version\":\"1.0.0\",\"versionCode\":2,\"summary\":\"Demo\",\"developerId\":\"$devId\",\"bundleUrl\":\"https://files.wogongzuo.dev/store/sample.stuffapp\",\"sha256\":\"$sha\",\"signature\":\"$devSig\",\"capabilities\":[\"storage\",\"theme\"]}]}"
        val rootSig = signB64(rootKp, catalogJson.toByteArray(Charsets.UTF_8))
        val escaped = catalogJson.replace("\\", "\\\\").replace("\"", "\\\"")
        return "{\"catalogJson\":\"$escaped\",\"signature\":\"$rootSig\"}"
    }

    @Test
    fun validCatalogAndSignedBundle_passVerification() {
        val rootKp = generateEd25519()
        val devKp = generateEd25519()
        val zip = buildZip("{\"id\":\"dev.acme.demo\",\"name\":\"Sample\",\"version\":\"1.0.0\",\"kind\":\"web\",\"entry\":\"index.html\",\"capabilities\":[\"storage\",\"theme\"]}")
        val envelope = buildSignedEnvelope(rootKp, "acme", devKp, "dev.acme.demo", zip)

        val catalogRes = VerifiedCatalogVerifier.parseAndVerifyCatalog(envelope, listOf(spkiB64(rootKp)))
        assertTrue(catalogRes.isSuccess)
        val catalog = catalogRes.getOrThrow()
        assertEquals(1, catalog.apps.size)

        val bundleRes = VerifiedCatalogVerifier.verifyBundleForInstall(catalog.apps.first(), catalog, zip)
        assertTrue(bundleRes.isSuccess)
    }

    @Test
    fun unconfiguredRootKeys_orTamperedCatalog_orUntrustedRoot_failClosed() {
        val rootKp = generateEd25519()
        val otherRootKp = generateEd25519()
        val devKp = generateEd25519()
        val zip = buildZip("{\"id\":\"dev.acme.demo\",\"name\":\"Sample\",\"kind\":\"web\"}")
        val envelope = buildSignedEnvelope(rootKp, "acme", devKp, "dev.acme.demo", zip)

        assertTrue(VerifiedCatalogVerifier.parseAndVerifyCatalog(envelope, emptyList()).isFailure)
        assertTrue(VerifiedCatalogVerifier.parseAndVerifyCatalog(envelope, listOf(spkiB64(otherRootKp))).isFailure)
        val tampered = envelope.replace("Sample", "Tampered")
        assertTrue(VerifiedCatalogVerifier.parseAndVerifyCatalog(tampered, listOf(spkiB64(rootKp))).isFailure)
    }

    @Test
    fun badSha_badDevSig_missingDev_orDisallowedCapability_failVerification() {
        val rootKp = generateEd25519()
        val devKp = generateEd25519()
        val otherDevKp = generateEd25519()
        val zip = buildZip("{\"id\":\"dev.acme.demo\",\"name\":\"Sample\",\"kind\":\"web\",\"capabilities\":[\"storage\"]}")

        // Wrong SHA-256
        val badShaEnv = buildSignedEnvelope(rootKp, "acme", devKp, "dev.acme.demo", zip, overrideSha = "0".repeat(64))
        val badShaCat = VerifiedCatalogVerifier.parseAndVerifyCatalog(badShaEnv, listOf(spkiB64(rootKp))).getOrThrow()
        assertTrue(VerifiedCatalogVerifier.verifyBundleForInstall(badShaCat.apps.first(), badShaCat, zip).isFailure)

        // Wrong developer signature
        val badSigEnv = buildSignedEnvelope(rootKp, "acme", devKp, "dev.acme.demo", zip, overrideDevSig = signB64(otherDevKp, zip))
        val badSigCat = VerifiedCatalogVerifier.parseAndVerifyCatalog(badSigEnv, listOf(spkiB64(rootKp))).getOrThrow()
        assertTrue(VerifiedCatalogVerifier.verifyBundleForInstall(badSigCat.apps.first(), badSigCat, zip).isFailure)

        // Unallowlisted developer
        val noDevEnv = buildSignedEnvelope(rootKp, "acme", null, "dev.acme.demo", zip)
        val noDevCat = VerifiedCatalogVerifier.parseAndVerifyCatalog(noDevEnv, listOf(spkiB64(rootKp))).getOrThrow()
        assertTrue(VerifiedCatalogVerifier.verifyBundleForInstall(noDevCat.apps.first(), noDevCat, zip).isFailure)

        // Disallowed capability in manifest
        val badCapZip = buildZip("{\"id\":\"dev.acme.demo\",\"name\":\"Sample\",\"kind\":\"web\",\"capabilities\":[\"ai\"]}")
        val badCapEnv = buildSignedEnvelope(rootKp, "acme", devKp, "dev.acme.demo", badCapZip)
        val badCapCat = VerifiedCatalogVerifier.parseAndVerifyCatalog(badCapEnv, listOf(spkiB64(rootKp))).getOrThrow()
        assertTrue(VerifiedCatalogVerifier.verifyBundleForInstall(badCapCat.apps.first(), badCapCat, badCapZip).isFailure)
    }
}
