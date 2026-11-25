package com.eli.files

import android.util.Base64

object SecurityUtils {
    /**
     * Decrypts a Base64 encoded XOR-encrypted string.
     * The decryption is done in-memory and returns the original string.
     */
    fun decrypt(encryptedBase64: String, key: String): String {
        val encryptedData = Base64.decode(encryptedBase64, Base64.DEFAULT)
        val keyBytes = key.toByteArray()
        val decryptedData = ByteArray(encryptedData.size)
        
        for (i in encryptedData.indices) {
            decryptedData[i] = (encryptedData[i].toInt() xor keyBytes[i % keyBytes.size].toInt()).toByte()
        }
        
        return String(decryptedData)
    }
}
