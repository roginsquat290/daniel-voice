import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val robolectric = (findProperty("robolectric") as String?)?.toBoolean() == true

// Mots de passe de la clé de publication : jamais dans le dépôt.
// Lus dans local.properties (daniel.storePassword, daniel.keyPassword, daniel.keyAlias),
// sinon dans les variables d'environnement DANIEL_STORE_PASSWORD et DANIEL_KEY_PASSWORD.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String? = null): String? =
    localProps.getProperty(key)?.takeIf { it.isNotBlank() } ?: env?.let { System.getenv(it) }?.takeIf { it.isNotBlank() }
val releaseStoreFile = rootProject.file("keystore/daniel.jks")
val releaseStorePassword = signingValue("daniel.storePassword", "DANIEL_STORE_PASSWORD")
val releaseKeyPassword = signingValue("daniel.keyPassword", "DANIEL_KEY_PASSWORD")
val releaseKeyAlias = signingValue("daniel.keyAlias") ?: "daniel"
val canSignRelease = releaseStoreFile.exists() && releaseStorePassword != null && releaseKeyPassword != null

android {
    namespace = "com.daniel.voice"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.daniel.voice"
        minSdk = 26
        targetSdk = 36
        versionCode = 23
        versionName = "1.13.1"
        ndk {
            // 64 bits (IA locale) + 32 bits (anciens téléphones, sans IA locale)
            abiFilters += setOf("arm64-v8a", "armeabi-v7a")
        }
        // Adresse de contact et formulaire de signalement de l'éditeur : dans local.properties, jamais dans le dépôt public
        // (daniel.contact, daniel.reportUrl, daniel.reportField ; voir docs/play/PAS-A-PAS.md)
        fun own(key: String) = "\"" + (localProps.getProperty(key) ?: "").replace("\\", "").replace("\"", "") + "\""
        buildConfigField("String", "CONTACT", own("daniel.contact"))
        buildConfigField("String", "REPORT_URL", own("daniel.reportUrl"))
        buildConfigField("String", "REPORT_FIELD", own("daniel.reportField"))
    }
    buildFeatures { buildConfig = true }

    // Deux éditions du même code, avec la même identité (com.daniel.voice) :
    //  - complet : distribuée par GitHub, où l'IA fait elle-même les gestes et mène des missions ;
    //  - play : pour Google Play, dont les règles interdisent à une IA d'enchaîner seule des gestes par l'accessibilité.
    // Ce qui les sépare est écrit dans l'objet Edition (src/complet/java, src/play/java) et dans src/play/AndroidManifest.xml.
    flavorDimensions += "edition"
    productFlavors {
        create("complet") {
            dimension = "edition"
            isDefault = true
        }
        create("play") {
            dimension = "edition"
        }
    }

    signingConfigs {
        create("release") {
            // Keystore générée localement pour pouvoir installer et mettre à jour l'APK.
            if (canSignRelease) {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // La clé et ses mots de passe ne sont pas dans le dépôt public : sans eux, l'APK est signé avec la clé de debug.
            signingConfig = if (canSignRelease) signingConfigs.getByName("release")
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            // Plusieurs classes de tests à la fois : -PtestForks=3 (2 Go chacune)
            it.maxParallelForks = (findProperty("testForks") as String?)?.toIntOrNull() ?: 1
            // Captures d'écran Robolectric (ScreenCapturesTest) : -Pcaptures=true, dossier facultatif -PcapturesDir=...
            findProperty("captures")?.let { v -> it.systemProperty("daniel.captures", v.toString()) }
            findProperty("capturesDir")?.let { v -> it.systemProperty("daniel.captures.dir", v.toString()) }
        }
    }

    // Tests d'écran Robolectric (src/testRobolectric) : ils téléchargent les images Android
    // (android-all, plusieurs centaines de Mo) depuis Maven Central. Activés avec -Probolectric=true
    // (ou robolectric=true dans gradle.properties) là où le réseau le permet.
    // Communs aux deux éditions : src/test et src/testRobolectric. Propres à une édition : src/testComplet et src/testPlay (JVM),
    // src/testRobolectricComplet et src/testRobolectricPlay (écrans).
    if (robolectric) {
        sourceSets.getByName("test").java.srcDir("src/testRobolectric/java")
        sourceSets.getByName("test").resources.srcDir("src/testRobolectric/resources")
        sourceSets.getByName("testComplet").java.srcDir("src/testRobolectricComplet/java")
        sourceSets.getByName("testPlay").java.srcDir("src/testRobolectricPlay/java")
    }
}

// Le manifeste livré (fusionné, bibliothèques comprises) est relu par les tests de chaque édition : ManifestPlayTest et ManifestCompletTest.
androidComponents {
    onVariants(selector().withBuildType("release")) { v ->
        val manifest = v.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        tasks.withType<Test>().configureEach {
            if (name.equals("test${v.flavorName}DebugUnitTest", ignoreCase = true)) {
                inputs.file(manifest).withPropertyName("manifesteLivre")
                jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Ddaniel.manifest=" + manifest.get().asFile.path) })
            }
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
    // Les yeux de Daniel : caméra (CameraX) et lecture de texte sur l'appareil (ML Kit)
    implementation("androidx.activity:activity-ktx:1.13.1")
    implementation("androidx.camera:camera-camera2:1.7.0")
    implementation("androidx.camera:camera-lifecycle:1.7.0")
    implementation("androidx.camera:camera-view:1.7.0")
    // Service lié au cycle de vie
    implementation("androidx.lifecycle:lifecycle-service:2.9.4")
    // Versions « légères » : les modèles sont fournis par les services Google du téléphone (APK plus petit)
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.2")
    // Traduction d'une photo (sur l'appareil), langues non latines, QR codes, scanner de documents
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
    // org.json réel pour les tests JVM (celui d'android.jar n'est qu'un squelette)
    testImplementation("org.json:json:20250517")
    if (robolectric) {
        // Tests d'écran sans émulateur (Robolectric)
        testImplementation("org.robolectric:robolectric:4.18.1")
        testImplementation("androidx.test:core-ktx:1.7.0")
        testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    }
}
