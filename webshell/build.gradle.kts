// Template for "Build APK": BloomCode bundles the unsigned APK, then adds the website and signs it on the phone.
plugins { id("com.android.application") }

android {
    namespace = "com.bloomshell"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.bloomshell.template"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
    }
    sourceSets["main"].java.srcDir("src/shared/java")
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint { checkReleaseBuilds = false }
}
