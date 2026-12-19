package com.eli.appstore.domain

data class VerifiedDeveloper(
    val id: String,
    val displayName: String,
    val publicKeyBase64: String,
    val website: String = ""
)

data class VerifiedAppEntry(
    val id: String,
    val name: String,
    val version: String,
    val versionCode: Int,
    val summary: String,
    val developerId: String,
    val bundleUrl: String,
    val sha256: String,
    val signatureBase64: String,
    val capabilities: Set<String> = emptySet()
)

data class VerifiedCatalogDocument(
    val schemaVersion: Int,
    val generatedAt: String,
    val developers: Map<String, VerifiedDeveloper>,
    val apps: List<VerifiedAppEntry>
)
