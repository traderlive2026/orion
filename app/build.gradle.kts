import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// chave/chave.properties fica só no seu computador (está no .gitignore)
val chave = Properties().apply {
    val f = rootProject.file("chave/chave.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.traderlive.orion"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.traderlive.orion"
        minSdk = 23
        targetSdk = 35
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 33
        versionName = "1.9.14"
        buildConfigField("String", "URL_VERSAO",
            "\"https://raw.githubusercontent.com/traderlive2026/orion/main/dist/versao.json\"")
        // Endereço do painel no Cloudflare. Sem o arquivo, a opção não aparece no app
        val painel = rootProject.file("painel/endereco.txt").takeIf { it.exists() }?.readText()?.trim().orEmpty()
        buildConfigField("String", "URL_PAINEL", "\"$painel\"")
    }
    signingConfigs {
        if (chave.containsKey("senha")) create("release") {
            storeFile = rootProject.file("chave/orion.jks")
            storePassword = chave.getProperty("senha")
            keyAlias = "orion"
            keyPassword = chave.getProperty("senha")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://repo1.maven.org/maven2")
            it.systemProperty("sun.net.http.allowRestrictedHeaders", "true")
        }
    }
    lint { checkReleaseBuilds = false }
}

dependencies {
    val media3 = "1.10.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-exoplayer-rtsp:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("com.squareup.okhttp3:okhttp:5.3.2")
    implementation("androidx.core:core:1.13.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")

    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("androidx.test:monitor:1.8.0")
    testImplementation("org.robolectric:robolectric:4.16")
}
