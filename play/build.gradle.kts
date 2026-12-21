plugins { id("com.android.application") version "8.10.1" }

android {
    namespace = "com.iptvplayer.play"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.fatihkoc.ftvplayer"
        minSdk = 23
        targetSdk = 36
        versionCode = providers.gradleProperty("ftvVersionCode").orNull?.toInt() ?: 351
        versionName = providers.gradleProperty("ftvVersionName").orNull ?: "1.0.351"
    }
    val upload = listOf("FTV_PLAY_UPLOAD_KEYSTORE", "FTV_PLAY_UPLOAD_STORE_PASSWORD",
        "FTV_PLAY_UPLOAD_KEY_ALIAS", "FTV_PLAY_UPLOAD_KEY_PASSWORD").map { System.getenv(it) }
    if (upload.all { !it.isNullOrBlank() }) {
        signingConfigs.create("playUpload") {
            storeFile = file(checkNotNull(upload[0]))
            storePassword = checkNotNull(upload[1])
            keyAlias = checkNotNull(upload[2])
            keyPassword = checkNotNull(upload[3])
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("playUpload")
    } else if (providers.gradleProperty("requirePlaySigning").orNull == "true") {
        error("F TV Play release requires the matching upload keystore/signing inputs.")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
}
