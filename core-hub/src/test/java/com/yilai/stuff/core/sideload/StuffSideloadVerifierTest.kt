package com.yilai.stuff.core.sideload

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator
import java.security.Signature
import java.util.Base64

class StuffSideloadVerifierTest {

    @Test
    fun `sha256Hex matches known vector`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            StuffSideloadVerifier.sha256Hex("abc".toByteArray(Charsets.UTF_8))
        )
    }

    @Test
    fun `verifyEd25519 verifies valid signature and rejects tampered payload`() {
        val kpg = runCatching { KeyPairGenerator.getInstance("Ed25519") }.getOrNull() ?: return
        val kp = kpg.generateKeyPair()
        val payload = "stuffapp-v1".toByteArray(Charsets.UTF_8)
        val signer = Signature.getInstance("Ed25519")
        signer.initSign(kp.private)
        signer.update(payload)
        val sigB64 = Base64.getEncoder().encodeToString(signer.sign())
        val pubB64 = Base64.getEncoder().encodeToString(kp.public.encoded)

        assertTrue(StuffSideloadVerifier.verifyEd25519(payload, sigB64, pubB64))
        assertFalse(StuffSideloadVerifier.verifyEd25519("tampered".toByteArray(), sigB64, pubB64))
        assertFalse(StuffSideloadVerifier.verifyEd25519(payload, "", pubB64))
    }
}
