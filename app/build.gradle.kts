plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("androidx.room")
}

android { namespace = "com.lifetrack.app"; compileSdk = 35
    defaultConfig {
        applicationId = "com.lifetrack.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 339
        versionName = "0.32.19-dev"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Debug builds can target the Android emulator. Release builds are validated below.
        val configuredApiUrl = providers.gradleProperty("LIFETRACK_API_URL").orNull?.trim().orEmpty()
        buildConfigField("String", "API_BASE_URL", "\"${configuredApiUrl.ifBlank { "http://10.0.2.2:8000" }}\"")
        fun configValue(key: String) = providers.gradleProperty(key).orNull?.trim().orEmpty()
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${configValue("GOOGLE_WEB_CLIENT_ID").ifBlank { "741459263128-6i7ropco8bv9sc7ldj4lvqhimdrnplf1.apps.googleusercontent.com" }}\"")
        buildConfigField("String", "FIREBASE_API_KEY", "\"${configValue("FIREBASE_API_KEY")}\"")
        buildConfigField("String", "FIREBASE_APP_ID", "\"${configValue("FIREBASE_APP_ID")}\"")
        buildConfigField("String", "FIREBASE_PROJECT_ID", "\"${configValue("FIREBASE_PROJECT_ID")}\"")
        buildConfigField("String", "FIREBASE_SENDER_ID", "\"${configValue("FIREBASE_SENDER_ID")}\"")
    }
    // Firma de release OPCIONAL: solo se aplica si defines LIFETRACK_KEYSTORE en ~/.gradle/gradle.properties.
    // Nunca guardes el keystore ni sus contraseñas dentro del repositorio.
    signingConfigs {
        create("release") {
            val keystorePath = project.findProperty("LIFETRACK_KEYSTORE") as String?
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = project.findProperty("LIFETRACK_KEYSTORE_PASSWORD") as String?
                keyAlias = project.findProperty("LIFETRACK_KEY_ALIAS") as String?
                keyPassword = project.findProperty("LIFETRACK_KEY_PASSWORD") as String?
            }
        }
    }
    buildTypes {
        release {
            // Release variants must never inherit emulator URLs or incomplete external-service configuration.
            val releaseApiUrl = providers.gradleProperty("LIFETRACK_API_URL").orNull?.trim().orEmpty()
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
            // R8 sigue desactivado hasta probar un APK release en un teléfono (ver docs/PUBLICACION.md).
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (project.hasProperty("LIFETRACK_KEYSTORE")) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    // Robolectric necesita recursos de Android; los tests de dominio usan android.location.Location.
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // Robolectric descarga android-all-instrumented durante la ejecución.
                // Usar el mirror público de Maven Central evita depender exclusivamente
                // del endpoint repo1.maven.org que respondió HTTP 429 en CI.
                // La propiedad oficial de Robolectric permite cambiar este endpoint
                // sin modificar las pruebas ni sus aserciones.
                it.systemProperty(
                    "robolectric.dependency.repo.url",
                    "https://maven-central.storage-download.googleapis.com/maven2/"
                )
                it.systemProperty("robolectric.dependency.repo.id", "google-maven-central")
            }
        }
        animationsDisabled = true
    }
    testBuildType = "debug"
}

room {
    // Room 2.7.2 provides the KSP2-compatible processor; schema output remains tracked and cache-safe.
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.10.0")
    // Activity Result APIs are provided by Activity and require a modern Fragment runtime.
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("com.google.android.gms:play-services-location:21.3.0")
    // Select Vulkan automatically on supported devices and retain OpenGL ES as a fallback.
    // The multi-backend artifact is intentionally used to avoid locking every device to
    // the OpenGL renderer that crashed in the Android 10 emulator (SIGSEGV in libmaplibre.so).
    implementation("org.maplibre.gl:android-sdk-vulkan-opengl:13.8.0")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")
    implementation("androidx.datastore:datastore-preferences:1.1.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    // Exercises production Room migrations against reconstructed legacy SQLite fixtures.
    androidTestImplementation("androidx.sqlite:sqlite-framework:2.4.0")
}

// Fail closed: do not create a release package with placeholder endpoints or incomplete services.
val validateReleaseConfiguration = tasks.register("validateReleaseConfiguration") {
    doLast {
        val apiUrl = providers.gradleProperty("LIFETRACK_API_URL").orNull?.trim().orEmpty()
        require(apiUrl.startsWith("https://") && !apiUrl.contains("example.invalid")) {
            "Release blocked: define LIFETRACK_API_URL as the real HTTPS API endpoint."
        }
        val firebaseKeys = listOf("FIREBASE_API_KEY", "FIREBASE_APP_ID", "FIREBASE_PROJECT_ID", "FIREBASE_SENDER_ID")
        val missingFirebase = firebaseKeys.filter { providers.gradleProperty(it).orNull?.isBlank() != false }
        require(missingFirebase.isEmpty()) {
            "Release blocked: missing Firebase client configuration: " + missingFirebase.joinToString()
        }

        // A release build must be distributable: require an explicit, existing
        // keystore and all signing credentials. Never silently produce an
        // unsigned release or fall back to the debug signing key.
        val keystorePath = providers.gradleProperty("LIFETRACK_KEYSTORE").orNull?.trim().orEmpty()
        val keystorePassword = providers.gradleProperty("LIFETRACK_KEYSTORE_PASSWORD").orNull.orEmpty()
        val keyAlias = providers.gradleProperty("LIFETRACK_KEY_ALIAS").orNull?.trim().orEmpty()
        val keyPassword = providers.gradleProperty("LIFETRACK_KEY_PASSWORD").orNull.orEmpty()
        require(keystorePath.isNotBlank() && file(keystorePath).isFile) {
            "Release blocked: define LIFETRACK_KEYSTORE as an existing signing keystore file."
        }
        require(keystorePassword.isNotBlank() && keyAlias.isNotBlank() && keyPassword.isNotBlank()) {
            "Release blocked: provide LIFETRACK_KEYSTORE_PASSWORD, LIFETRACK_KEY_ALIAS and LIFETRACK_KEY_PASSWORD."
        }
    }
}

tasks.configureEach {
    if (name == "preReleaseBuild") {
        dependsOn(validateReleaseConfiguration)
    }
}
