package com.eli.files

object Constants {
    private const val ENCRYPTED_GITHUB_TOKEN = "IQAYDQYjLwAqESZ3WC4zRwJHIhpVLnUeL100FCgHHV0NGREmIgcYAxovIzwfA10/AyMDGHgrMTwNXQkpBTQCOi8zFi5UIysJJCEGICNyPlkxNhFCOi0rPgQuVDQ3"
    private const val OBFUSCATION_KEY = "FilesAppKey"

    /**
     * Decrypts the GitHub token in memory when accessed.
     */
    val GITHUB_TOKEN: String
        get() = SecurityUtils.decrypt(ENCRYPTED_GITHUB_TOKEN, OBFUSCATION_KEY)

    const val GITHUB_OWNER = "itselii938"
    const val GITHUB_REPO = "Files"
    const val P2P_PORT = 8888
}
