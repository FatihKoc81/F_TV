plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val prepareArtworkMetadata by tasks.registering(Sync::class) {
    from(rootProject.file("paketler/tmdb.json.gz")){rename{"tmdb.json.pack"}}
    from(rootProject.file("paketler/tmdb-independent-artwork.json.gz")){rename{"tmdb-independent-artwork.json.pack"}}
    into(layout.buildDirectory.dir("generated/ftv-artwork"))
}
tasks.matching { it.name == "preBuild" }.configureEach { dependsOn(prepareArtworkMetadata) }

android {
    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/ftv-artwork"))
    namespace = "com.iptvplayer.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.iptvplayer.app"
        minSdk = 21
        targetSdk = 35
        // Kumanda testleri (app/src/androidTest): .github/workflows/tv-gezinme.yml; -PtestRunner=... ile öteki test seçilir
        testInstrumentationRunner = (project.findProperty("testRunner") as String?) ?: "com.iptvplayer.app.TvPopulatedNavigationFixture"
        // CI her derlemede numarayı artırır, böylece yeni APK eskisinin üzerine kurulur
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: ("1.0." + ((project.findProperty("versionCode") as String?) ?: "0"))
        // Güncellemelerin alınacağı GitHub deposu (CI kendi deposunu otomatik yazar)
        val repo = (project.findProperty("updateRepo") as String?) ?: "FatihKoc81/F_TV"
        buildConfigField("String", "UPDATE_REPO", "\"$repo\"")
    }

    // Aynı uygulamanın iki markası: F TV ve İBRAHİM (ayrı paket adı, yan yana kurulur)
    flavorDimensions += "marka"
    productFlavors {
        create("ftv") {
            dimension = "marka"
            // F TV Test (-PtestApp, yalnız .github/workflows/ftv-test.yml): aynı kod, telefondaki ayrı deneme uygulaması
            val testApp = project.hasProperty("testApp")
            val ad = if (testApp) "F TV Test" else "F TV"
            if (testApp) applicationId = "com.fatihkoc.ftvtest"
            resValue("string", "app_name", ad)
            buildConfigField("String", "APP_NAME", "\"$ad\"")
            buildConfigField("String", "APK_NAME", if (testApp) "\"F-TV-Test.apk\"" else "\"F-TV.apk\"")
            buildConfigField("String", "RELEASE_PREFIX", if (testApp) "\"ftv-test-\"" else "\"\"")
        }
        create("ibrahim") {
            dimension = "marka"
            applicationId = "com.iptvplayer.ibrahim"
            resValue("string", "app_name", "İBRAHİM")
            buildConfigField("String", "APP_NAME", "\"İBRAHİM\"")
            buildConfigField("String", "APK_NAME", "\"IBRAHIM.apk\"")
            // Ayrı sürüm hattı: yalnız "ibrahim" dalından derlenen "ibrahim-v1.0.N" sürümleri
            buildConfigField("String", "RELEASE_PREFIX", "\"ibrahim-\"")
        }
    }

    // Signing credentials are supplied outside the repository.
    val signingStorePath = providers.gradleProperty("RELEASE_STORE_FILE")
        .orElse(providers.environmentVariable("RELEASE_STORE_FILE")).orNull
    val signingStorePassword = providers.gradleProperty("RELEASE_STORE_PASSWORD")
        .orElse(providers.environmentVariable("RELEASE_STORE_PASSWORD")).orNull
    val signingKeyAlias = providers.gradleProperty("RELEASE_KEY_ALIAS")
        .orElse(providers.environmentVariable("RELEASE_KEY_ALIAS")).orNull
    val signingKeyPassword = providers.gradleProperty("RELEASE_KEY_PASSWORD")
        .orElse(providers.environmentVariable("RELEASE_KEY_PASSWORD")).orNull

    val hasReleaseSigning = !signingStorePath.isNullOrBlank() &&
        !signingStorePassword.isNullOrBlank() && !signingKeyAlias.isNullOrBlank() &&
        !signingKeyPassword.isNullOrBlank() && rootProject.file(signingStorePath).isFile

    if (hasReleaseSigning) {
        signingConfigs {
            create("privateRelease") {
                storeFile = rootProject.file(signingStorePath!!)
                storePassword = signingStorePassword
                keyAlias = signingKeyAlias
                keyPassword = signingKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // 2026-12-03: TV'de 1.0.73/74 hiç açılmadı (ekranda hiçbir şey olmadı); küçültme (R8) kapalı, test edilen kodla aynı
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without private signing inputs, Gradle produces an unsigned release APK.
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("privateRelease")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
            it.maxHeapSize = "2g"
            it.forkEvery = 1  // her test temiz bir süreçte (ekran görüntüleri birbirine karışmasın)
            it.testLogging { exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    val media3 = "1.5.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-dash:$media3")
    implementation("androidx.media3:media3-ui:$media3")

    implementation("io.coil-kt:coil-compose:2.7.0")

    testImplementation("junit:junit:4.13.2")
    // Ekran görüntüsü testleri (emülatörsüz, Robolectric ile gerçek çizim)
    testImplementation(composeBom)
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
