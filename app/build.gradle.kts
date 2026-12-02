plugins { id("com.android.application") }
android {
    namespace = "com.jbatomic.sms"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.jbatomic.sms"
        minSdk = 29
        targetSdk = 35
        versionCode = 23
        versionName = "0.6.5-alpha.1"
        val cert = System.getenv("ANDROID_CERT_SHA256") ?: ""
        require(cert.isEmpty() || cert.matches(Regex("[a-f0-9]{64}")))
        buildConfigField("String", "CERT_SHA256", "\"$cert\"")
    }
    buildFeatures { buildConfig = true }
    val releaseStore = System.getenv("ANDROID_KEYSTORE_PATH")
    if (!releaseStore.isNullOrBlank()) {
        signingConfigs {
            create("production") {
                storeFile = file(releaseStore)
                storeType = "JKS"
                storePassword = requireNotNull(System.getenv("ANDROID_KEYSTORE_PASSWORD"))
                keyAlias = requireNotNull(System.getenv("ANDROID_KEY_ALIAS"))
                keyPassword = requireNotNull(System.getenv("ANDROID_KEY_PASSWORD"))
            }
        }
        buildTypes { getByName("release") { signingConfig = signingConfigs.getByName("production") } }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
    implementation("androidx.core:core:1.15.0")
    implementation("org.fossify:mmslib:1.0.1")
}
