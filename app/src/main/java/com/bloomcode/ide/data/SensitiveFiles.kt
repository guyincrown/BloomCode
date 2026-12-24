package com.bloomcode.ide.data

private val ENV_TEMPLATES = setOf(".env.example", ".env.sample", ".env.template", ".env.dist", ".env.defaults")
private val SECRET_NAMES = setOf(
    ".npmrc", ".netrc", ".pypirc", ".git-credentials", ".htpasswd", "id_rsa", "id_dsa", "id_ecdsa", "id_ed25519",
    "credentials.json", "secrets.json", "secrets.yml", "secrets.yaml", "secret.json", "client_secret.json",
)
private val SECRET_SUFFIXES = listOf(".pem", ".key", ".p12", ".pfx", ".p8", ".jks", ".keystore", ".env")

internal fun isSensitiveForExport(name: String): Boolean {
    val n = name.lowercase()
    if (n.startsWith(".env")) return n !in ENV_TEMPLATES
    if (n in SECRET_NAMES) return true
    if (n.startsWith("service-account") && n.endsWith(".json")) return true
    return SECRET_SUFFIXES.any { n.endsWith(it) }
}
