import groovy.json.JsonSlurper
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val pushConfig = file("google-services.json")

android {
    // Ship the same native cores in regular installs and the game test build.
    packaging.jniLibs.keepDebugSymbols += "**/libsegaclub.so"
    listOf("release", "debug").forEach {
        sourceSets.getByName(it).jniLibs.srcDir("src/lockstep/jniLibs")
    }
    sourceSets.getByName("main").assets.srcDir("../server/src/games")
    namespace = "com.shahsara.segaclub"
    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.shahsara.segaclub"
        minSdk = 24
        targetSdk = 36
        versionCode = 54
        versionName = "1.8.4"

        if (pushConfig.isFile) {
            val config = JsonSlurper().parse(pushConfig) as Map<*, *>
            val project = config["project_info"] as Map<*, *>
            val client = (config["client"] as List<*>).map { it as Map<*, *> }.first {
                val info = it["client_info"] as Map<*, *>
                (info["android_client_info"] as Map<*, *>)["package_name"] == applicationId
            }
            resValue("string", "google_app_id", (client["client_info"] as Map<*, *>)["mobilesdk_app_id"] as String)
            resValue("string", "google_api_key", ((client["api_key"] as List<*>).first() as Map<*, *>)["current_key"] as String)
            resValue("string", "gcm_defaultSenderId", project["project_number"] as String)
            resValue("string", "project_id", project["project_id"] as String)
        }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val signingFile = rootProject.file("signing.properties")
    val localSigning = if (signingFile.isFile) {
        val values = Properties().apply { signingFile.inputStream().use { load(it) } }
        signingConfigs.create("releaseConfig") {
            storeFile = rootProject.file(values.getProperty("storeFile", "sega-keystore.jks"))
            storePassword = values.getProperty("storePassword")
            keyAlias = values.getProperty("keyAlias")
            keyPassword = values.getProperty("keyPassword")
        }
    } else null

    buildTypes {
        debug {
            if (localSigning != null) signingConfig = localSigning
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            if (localSigning != null) signingConfig = localSigning
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("lockstep") {
            initWith(getByName("release"))
            versionNameSuffix = "-lockstep.2"
            matchingFallbacks += listOf("release")
        }
    }
    if (pushConfig.isFile) {
        sourceSets.getByName("main").kotlin.srcDir("src/push/java")
        listOf("debug", "release", "lockstep").forEach {
            sourceSets.getByName(it).manifest.srcFile("src/push/AndroidManifest.xml")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        resValues = true
    }
}

dependencies {
    if (pushConfig.isFile) implementation("com.google.firebase:firebase-messaging:24.1.2")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation("androidx.compose.material:material-icons-extended")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.credentials:credentials:1.6.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.6.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("com.google.android.gms:play-services-auth:21.2.0")
    testImplementation(libs.junit)
    testImplementation("org.json:json:20180813")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
