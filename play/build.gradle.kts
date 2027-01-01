plugins {
    id("com.android.application") version "8.10.1"
    id("org.jetbrains.kotlin.android") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
}

val prepareArtworkMetadata by tasks.registering(Sync::class) {
    from(rootProject.file("../paketler/tmdb.json.gz")){rename{"tmdb.json.pack"}}
    from(rootProject.file("../paketler/tmdb-independent-artwork.json.gz")){rename{"tmdb-independent-artwork.json.pack"}}
    into(layout.buildDirectory.dir("generated/ftv-artwork"))
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareArtworkMetadata) }

android {
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/ftv-artwork"))
    namespace = "com.iptvplayer.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.fatihkoc.ftvplayer"
        minSdk = 24
        targetSdk = 36
        // Öteki denemeler (DownJumpProbe, HttpLoginProbe, PinProbe) -PftvTestRunner=... ile ayrı test APK'sı olarak derlenir (play-aab.yml)
        testInstrumentationRunner = "com.iptvplayer.app." + (providers.gradleProperty("ftvTestRunner").orNull ?: "TvPopulatedNavigationFixture")
        resValue("string", "app_name", "F TV")
        buildConfigField("String", "APP_NAME", "\"F TV\"")
        buildConfigField("String", "FLAVOR", "\"ftv\"")
        versionCode = providers.gradleProperty("ftvVersionCode").orNull?.toInt() ?: 390
        versionName = providers.gradleProperty("ftvVersionName").orNull ?: "1.1.3"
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
    buildFeatures { compose = true; buildConfig = true }
    kotlinOptions { jvmTarget = "17" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("com.google.firebase:firebase-auth:24.0.1")
    implementation("com.google.firebase:firebase-database:22.0.0")
    implementation("com.google.firebase:firebase-appcheck-playintegrity:19.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.6.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.6.1")
    implementation("androidx.media3:media3-ui:1.6.1")
}
