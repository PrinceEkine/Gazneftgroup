plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.google.services)
    alias(libs.plugins.crashlytics)
}

/**
 * Web OAuth client ID used for Google sign-in (Credential Manager needs the
 * *web* client, not the Android one). Resolved from, in order: the
 * GOOGLE_WEB_CLIENT_ID Gradle property / env var, then the `oauth_client`
 * entry of type 3 in google-services.json, which Firebase adds once the app's
 * SHA-1 fingerprint is registered and the Google provider is enabled.
 */
val googleWebClientId: String = run {
    val explicit = (project.findProperty("GOOGLE_WEB_CLIENT_ID") as String?)
        ?: System.getenv("GOOGLE_WEB_CLIENT_ID")
    if (!explicit.isNullOrBlank()) return@run explicit
    val json = file("google-services.json")
    if (!json.exists()) return@run ""
    @Suppress("UNCHECKED_CAST")
    val root = groovy.json.JsonSlurper().parseText(json.readText()) as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    val clients = root["client"] as? List<Map<String, Any?>> ?: emptyList()
    @Suppress("UNCHECKED_CAST")
    clients.flatMap { (it["oauth_client"] as? List<Map<String, Any?>>) ?: emptyList() }
        .firstOrNull { (it["client_type"] as? Number)?.toInt() == 3 }
        ?.get("client_id") as? String ?: ""
}

/**
 * Single-Firebase-project rule: Android, web and the admin API must share ONE
 * Firebase project AND one Firestore database. The web app uses a NAMED
 * database (see firebase-applet-config.json `firestoreDatabaseId`), not
 * "(default)" — this default must stay in lockstep with it. Override with
 * -PFIRESTORE_DATABASE_ID=... (or env) when the project moves.
 */
val firestoreDatabaseId: String = (
    (project.findProperty("FIRESTORE_DATABASE_ID") as String?)
        ?: System.getenv("FIRESTORE_DATABASE_ID")
    )?.takeIf { it.isNotBlank() } ?: "ai-studio-8d1e68ad-6f15-40e6-9245-d509752bfc2d"

/** Release inputs, each overridable with `-PNAME=value` or the same-named env var. */
val appVersionCode: Int =
    ((project.findProperty("VERSION_CODE") as String?) ?: System.getenv("VERSION_CODE"))
        ?.toIntOrNull() ?: 1
val appVersionName: String =
    ((project.findProperty("VERSION_NAME") as String?) ?: System.getenv("VERSION_NAME"))
        ?.takeIf { it.isNotBlank() } ?: "1.0.0"
val apiBaseUrl: String =
    ((project.findProperty("API_BASE_URL") as String?) ?: System.getenv("API_BASE_URL"))
        ?.takeIf { it.isNotBlank() } ?: "http://10.0.2.2:8080"
val releaseKeystoreFile: java.io.File? = run {
    val raw = (project.findProperty("GN_KEYSTORE_PATH") as String?)
        ?: System.getenv("GN_KEYSTORE_PATH")
    if (raw.isNullOrBlank()) null else file(raw).takeIf { it.exists() }
}
val releaseKeystorePassword: String? =
    (project.findProperty("GN_KEYSTORE_PASSWORD") as String?) ?: System.getenv("GN_KEYSTORE_PASSWORD")
val releaseKeyAlias: String? =
    (project.findProperty("GN_KEY_ALIAS") as String?) ?: System.getenv("GN_KEY_ALIAS")
val releaseKeyPassword: String? =
    (project.findProperty("GN_KEY_PASSWORD") as String?) ?: System.getenv("GN_KEY_PASSWORD")

/** Firebase project id from google-services.json; blank when the file is missing. */
val firebaseProjectId: String = run {
    val json = file("google-services.json")
    if (!json.exists()) return@run ""
    @Suppress("UNCHECKED_CAST")
    val root = groovy.json.JsonSlurper().parseText(json.readText()) as Map<String, Any?>
    @Suppress("UNCHECKED_CAST")
    val info = root["project_info"] as? Map<String, Any?>
    info?.get("project_id") as? String ?: ""
}

android {
    namespace = "com.gazneftgroup.mail"
    compileSdk = 35

    signingConfigs {
        // Shared debug keystore (committed on purpose) so CI, teammates and the
        // Firebase console all see the same SHA-1 for Google sign-in.
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        // Keystore is NEVER committed. Only referenced when the file exists.
        create("release") {
            releaseKeystoreFile?.let { storeFile = it }
            storePassword = releaseKeystorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }

    defaultConfig {
        applicationId = "com.gazneftgroup.mail"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
        buildConfigField("String", "FIRESTORE_DATABASE_ID", "\"$firestoreDatabaseId\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"$firebaseProjectId\"")
    }

    buildTypes {
        debug {
            // Emulator against a PC server: the Kotlin backend on :8080.
            // Override with -PAPI_BASE_URL=http://10.0.2.2:8080 if needed.
            buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
            isMinifyEnabled = false
        }
        release {
            // TODO(hosting): MUST pass the real backend URL with -PAPI_BASE_URL
            // (the default is the emulator loopback for local development).
            buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
            releaseKeystoreFile?.let { signingConfig = signingConfigs.getByName("release") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

// MockK's agent needs JVM self-attach; some hardened JDK builds disable it.
tasks.withType<Test> {
    jvmArgs("-Djdk.attach.allowAttachSelf=true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    // DI
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.navigation.compose)
    implementation(libs.hilt.work)
    ksp(libs.hilt.work.compiler)

    // Persistence + paging (offline-first inbox)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.room.paging)
    ksp(libs.room.compiler)
    implementation(libs.paging.runtime)
    implementation(libs.paging.compose)

    // Network
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)

    // Firebase
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)

    // Background sync
    implementation(libs.work.runtime)

    // Custom Tabs for the OAuth connect flow (falls back to the browser)
    implementation(libs.androidx.browser)

    implementation(libs.coil.compose)

    testImplementation(libs.junit)
    testImplementation(libs.turbine)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.mockk)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso)
}
