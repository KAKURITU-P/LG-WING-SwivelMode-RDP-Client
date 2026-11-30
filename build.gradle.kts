import java.util.Properties

plugins {
    id("com.android.application") version "8.4.2" apply false
    id("org.jetbrains.kotlin.android") version "1.9.23" apply false
}

// Release signing credentials live in local.properties (gitignored).
val localProperties = Properties().apply {
    file("local.properties").takeIf { it.isFile }?.inputStream()?.use { load(it) }
}

val useDebugSigning = (localProperties.getProperty("WINGRDP_USE_DEBUG_SIGNING") ?: "")
    .ifBlank { providers.gradleProperty("WINGRDP_USE_DEBUG_SIGNING").orElse("false").get() }

val wingrdpReleaseSigning = mapOf(
    "storeFile" to (localProperties.getProperty("WINGRDP_RELEASE_STORE_FILE") ?: ""),
    "storePassword" to (localProperties.getProperty("WINGRDP_RELEASE_STORE_PASSWORD") ?: ""),
    "keyAlias" to (localProperties.getProperty("WINGRDP_RELEASE_KEY_ALIAS") ?: ""),
    "keyPassword" to (localProperties.getProperty("WINGRDP_RELEASE_KEY_PASSWORD") ?: ""),
    "useDebugSigning" to useDebugSigning,
)

extra["wingrdpReleaseSigning"] = wingrdpReleaseSigning
