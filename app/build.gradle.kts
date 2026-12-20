plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.daniel.voice"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.daniel.voice"
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "1.7"
        ndk {
            // 64 bits (IA locale) + 32 bits (anciens téléphones, sans IA locale)
            abiFilters += setOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        create("release") {
            // Keystore générée localement pour pouvoir installer et mettre à jour l'APK.
            storeFile = file("../keystore/daniel.jks")
            storePassword = "daniel-voice"
            keyAlias = "daniel"
            keyPassword = "daniel-voice"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // La clé n'est pas dans le dépôt public : sans elle, l'APK est signé avec la clé de debug.
            signingConfig = if (file("../keystore/daniel.jks").exists()) signingConfigs.getByName("release")
            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    packaging {
        jniLibs {
            // Bibliothèques compressées : APK plus léger à télécharger
            useLegacyPackaging = true
            // L'IA locale n'existe pas en 32 bits : inutile d'embarquer son moteur
            excludes += setOf("lib/armeabi-v7a/libLiteRt.so", "lib/armeabi-v7a/libLiteRtClGlAccelerator.so", "lib/armeabi-v7a/liblitert_jni.so")
        }
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*",
                "META-INF/*.kotlin_module", "META-INF/versions/**", "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties"
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // IA locale (modèles Gemma / Qwen exécutés sur le téléphone)
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")
    // Détection du mot « Daniel » hors ligne, sans les bips de la reconnaissance Google
    implementation("com.alphacephei:vosk-android:0.3.75")
    implementation("net.java.dev.jna:jna:5.18.1@aar")
    // Visage : caméras (CameraX) + détection de visage et lecture de texte sur l'appareil (ML Kit)
    implementation("androidx.activity:activity-ktx:1.13.1")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    // Service lié au cycle de vie (caméra frontale en arrière-plan pour la lecture mains libres)
    implementation("androidx.lifecycle:lifecycle-service:2.9.4")
    // Versions « légères » : les modèles sont fournis par les services Google du téléphone (APK plus petit)
    implementation("com.google.android.gms:play-services-mlkit-face-detection:17.1.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")
    // Visionneuse : traduction en direct (sur l'appareil), langues non latines, QR codes, scanner de documents
    implementation("com.google.mlkit:translate:17.0.3")
    implementation("com.google.android.gms:play-services-mlkit-language-id:17.0.0")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-chinese:16.0.2")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-japanese:16.0.2")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-korean:16.0.2")
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-devanagari:16.0.2")
    implementation("com.google.android.gms:play-services-mlkit-barcode-scanning:18.3.1")
    implementation("com.google.android.gms:play-services-mlkit-document-scanner:16.0.0")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
