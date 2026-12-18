import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// La clé de signature n'est jamais dans le dépôt : elle arrive par variables d'environnement.
val keystorePath: String? = System.getenv("KBS_KEYSTORE_FILE")?.takeIf { it.isNotBlank() && file(it).isFile }

android {
    namespace = "com.kbs.words"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kbs.words"
        minSdk = 24
        targetSdk = 36
        versionCode = 10
        versionName = "1.6.0"
    }

    signingConfigs {
        if (keystorePath != null) {
            create("production") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KBS_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KBS_KEY_ALIAS")
                keyPassword = System.getenv("KBS_KEY_PASSWORD") ?: System.getenv("KBS_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Sans clé de production, signature de développement : installable, mais à ne pas publier.
            signingConfig = signingConfigs.findByName("production") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        noCompress += listOf("dbz")
    }

    lint {
        // Contrôle bloquant : aucun appel absent de la plus ancienne version acceptée (Android 7.0).
        checkOnly += "NewApi"
        abortOnError = true
        checkReleaseBuilds = false
    }
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":engine"))

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation-core")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("androidx.datastore:datastore-preferences:1.1.2")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
}
