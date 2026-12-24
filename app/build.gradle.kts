plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

base { archivesName.set("BloomCode") }

val keystorePath: String? = System.getenv("BLOOM_KEYSTORE_PATH")
val discordAppId: String = (System.getenv("DISCORD_APPLICATION_ID")
    ?: (project.findProperty("DISCORD_APPLICATION_ID") as String?) ?: "1581243410042454161").trim().ifEmpty { "1581243410042454161" }

// Optional: public https folder holding <asset_key>.png files (e.g. bloomcode_logo.png, lang_kotlin.png). Empty = use
// asset keys uploaded in the Discord Developer Portal.
val rpcAssetBaseUrl: String = (System.getenv("RPC_ASSET_BASE_URL") ?: (project.findProperty("RPC_ASSET_BASE_URL") as String?) ?: "").trim()

// GitHub OAuth App client id (Device Flow). Public value, never a secret; the client SECRET must never be put in the app.
val githubClientId: String = (System.getenv("BLOOM_GITHUB_CLIENT_ID") ?: (project.findProperty("GITHUB_CLIENT_ID") as String?) ?: "Ov23liF0Kecm13zvvZ9l").trim()
// Google OAuth *web* client id, used as serverClientId for Google sign-in. Empty = Google backup is hidden in the UI.
val googleWebClientId: String = (System.getenv("GOOGLE_WEB_CLIENT_ID") ?: (project.findProperty("GOOGLE_WEB_CLIENT_ID") as String?)
    ?: "927732749359-ie08gcnol8pknshoe0oegebcc4mihpj4.apps.googleusercontent.com").trim()

// The Discord Social SDK AAR ships headers and native libraries under prefab/ and jni/. Extract them once so the
// CMake bridge can link against them directly instead of relying on Prefab resolution of a local file AAR.
val discordSdkDir = layout.buildDirectory.dir("discord-sdk")
val extractDiscordSdk = tasks.register<Copy>("extractDiscordSdk") {
    from(zipTree(file("libs/discord_partner_sdk.aar"))) { include("prefab/**", "jni/**") }
    into(discordSdkDir)
}
tasks.matching { it.name.startsWith("configureCMake") || it.name.startsWith("buildCMake") }
    .configureEach { dependsOn(extractDiscordSdk) }

// "Build APK" ships the unsigned webshell APK inside BloomCode as an asset.
val shellAssets = layout.buildDirectory.dir("generated/webshell")
val copyWebShell = tasks.register<Copy>("copyWebShell") {
    dependsOn(":webshell:assembleRelease")
    from(rootProject.file("webshell/build/outputs/apk/release")) { include("*.apk"); rename(".*\\.apk", "webshell.bin") }
    into(shellAssets)
}
tasks.matching { (it.name.startsWith("merge") && it.name.endsWith("Assets")) || it.name.contains("lint", ignoreCase = true) }
    .configureEach { dependsOn(copyWebShell) }

android {
    namespace = "com.bloomcode.ide"
    compileSdk = 35
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "com.bloomcode.ide"
        minSdk = 26
        targetSdk = 28 // must stay <29 so the app can exec downloaded binaries (proot), like Termux
        versionCode = 6
        versionName = "1.0.4"
        buildConfigField("long", "DISCORD_APPLICATION_ID", "${discordAppId}L")
        buildConfigField("String", "GITHUB_CLIENT_ID", "\"${githubClientId}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${googleWebClientId}\"")
        buildConfigField("String", "RPC_ASSET_BASE_URL", "\"${rpcAssetBaseUrl}\"")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        externalNativeBuild {
            cmake {
                cppFlags += "-std=c++17"
                arguments += listOf("-DDISCORD_SDK_DIR=${discordSdkDir.get().asFile.absolutePath}")
            }
        }
    }

    sourceSets["main"].java.srcDir("../webshell/src/shared/java")
    sourceSets["main"].assets.srcDir(shellAssets.get().asFile)

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("BLOOM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("BLOOM_KEY_ALIAS")
                keyPassword = System.getenv("BLOOM_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false // R8 is untested with JGit and the Discord SDK
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // CI always signs with the real release key (BLOOM_KEYSTORE_PATH). Without it (a local build) fall back to the
            // debug key so the APK is still installable; never publish a build made that way.
            signingConfig = if (keystorePath != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1,INDEX.LIST,DEPENDENCIES,LICENSE*,NOTICE*}"
            excludes += "META-INF/*.SF"
            excludes += "META-INF/*.DSA"
            excludes += "META-INF/*.RSA"
        }
    }
    lint { abortOnError = false }
}

dependencies {
    implementation(files("libs/discord_partner_sdk.aar"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation:1.7.6")
    configurations.configureEach {
        resolutionStrategy.force("androidx.compose.foundation:foundation:1.7.6")
        resolutionStrategy.force("androidx.compose.foundation:foundation-layout:1.7.6")
    }
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.core:core-splashscreen:1.0.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.webkit:webkit:1.12.1")

    // Signs the APKs that "Build APK" makes.
    implementation("com.android.tools.build:apksig:8.7.3")

    // Pure-Java Git. 5.13.x is the last line that targets Java 8 class files, which Android can consume.
    implementation("org.eclipse.jgit:org.eclipse.jgit:5.13.3.202401111512-r") {
        exclude(group = "org.apache.httpcomponents")
    }
    implementation("org.slf4j:slf4j-nop:1.7.36")

    // Hub: background checks and the offline commit queue; libsodium sealed box for Actions secrets.
    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("com.goterl:lazysodium-android:5.1.0@aar")
    implementation("net.java.dev.jna:jna:5.14.0@aar")

    // Google sign-in (Credential Manager) and Drive appDataFolder authorization.
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // Android's own org.json is a stub in JVM unit tests
}
