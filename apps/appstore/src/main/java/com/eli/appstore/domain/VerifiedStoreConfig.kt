package com.eli.appstore.domain

/**
 * Verified Developer Store configuration.
 *
 * Root key rotation policy:
 * 1. Generate an Ed25519 keypair and export its X.509 SPKI public key as Base64.
 * 2. Add the new Base64 SPKI public key to [PINNED_ROOT_PUBLIC_KEYS_BASE64] before signing catalogs with it.
 * 3. Keep the previous root key in the list during the transition window, then remove it once older clients update.
 *
 * When [PINNED_ROOT_PUBLIC_KEYS_BASE64] is empty, verification fails closed and no catalog is trusted.
 */
object VerifiedStoreConfig {
    const val CATALOG_URL = "https://files.wogongzuo.dev/store/catalog.json"

    val PINNED_ROOT_PUBLIC_KEYS_BASE64: List<String> = emptyList()

    val ALLOWED_CAPABILITIES: Set<String> = setOf(
        "storage", "theme", "haptics", "clipboard", "capsule", "immersion"
    )
}
