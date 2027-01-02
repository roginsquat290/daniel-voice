import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val robolectric = (findProperty("robolectric") as String?)?.toBoolean() == true

// Mots de passe de la clé de publication : jamais dans le dépôt.
// Lus dans local.properties (guidage.storePassword, guidage.keyPassword, guidage.keyAlias),
// sinon dans les variables d'environnement GUIDAGE_STORE_PASSWORD et GUIDAGE_KEY_PASSWORD.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String? = null): String? =
    localProps.getProperty(key)?.takeIf { it.isNotBlank() } ?: env?.let { System.getenv(it) }?.takeIf { it.isNotBlank() }
val releaseStoreFile = rootProject.file("keystore/guidage/guidage.jks")
val releaseStorePassword = signingValue("guidage.storePassword", "GUIDAGE_STORE_PASSWORD")
val releaseKeyPassword = signingValue("guidage.keyPassword", "GUIDAGE_KEY_PASSWORD")
val releaseKeyAlias = signingValue("guidage.keyAlias") ?: "guidage"
val canSignRelease = releaseStoreFile.exists() && releaseStorePassword != null && releaseKeyPassword != null

android {
    namespace = "com.pasapasdev.guidage"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.pasapasdev.guidage"
        minSdk = 26
        targetSdk = 36
        versionCode = 33
        versionName = "2.2"
        // Essai sur un vrai téléphone (src/androidTest)
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Adresse de contact et formulaire de signalement de l'éditeur : dans local.properties, jamais dans le dépôt public
        // (guidage.contact, guidage.reportUrl, guidage.reportField ; voir docs/play/PAS-A-PAS.md)
        fun own(key: String) = "\"" + (localProps.getProperty(key) ?: "").replace("\\", "").replace("\"", "") + "\""
        buildConfigField("String", "CONTACT", own("guidage.contact"))
        buildConfigField("String", "REPORT_URL", own("guidage.reportUrl"))
        buildConfigField("String", "REPORT_FIELD", own("guidage.reportField"))
        // Le relais de l'IA incluse (dossier relais/) : sans son adresse (guidage.relayUrl), seule la clé Gemini de la personne est proposée
        own("guidage.relayUrl").let { require(it == "\"\"" || it.startsWith("\"https://")) { "guidage.relayUrl doit commencer par https://" }; buildConfigField("String", "RELAY_URL", it) }
    }
    buildFeatures { buildConfig = true }

    // Deux éditions du même code, avec la même identité (com.pasapasdev.guidage) :
    //  - complet : distribuée par GitHub, qui installe elle-même ses mises à jour ;
    //  - play : pour Google Play : l'accord est demandé avant le contrôle de l'écran, et un pas à pas ne fait aucun geste à la place de l'utilisateur.
    // Ce qui les sépare est écrit dans l'objet Edition (src/complet/java, src/play/java) et dans src/complet/AndroidManifest.xml.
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
        resources {
            excludes += setOf(
                "META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*",
                "META-INF/*.kotlin_module", "META-INF/versions/**", "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties"
            )
        }
        // Les voix naturelles se calculent sur un processeur de 64 bits. Ailleurs, seul reste le petit fichier sans lequel
        // Android refuserait d'installer Guidâge ; VoicePack.fits ne les propose alors pas.
        jniLibs {
            useLegacyPackaging = true   // compressé : 7 Mo à télécharger au lieu de 19
            excludes += listOf("armeabi-v7a", "x86", "x86_64").map { "lib/$it/libonnxruntime.so" }
        }
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            // Plusieurs classes de tests à la fois : -PtestForks=3 (2 Go chacune)
            it.maxParallelForks = (findProperty("testForks") as String?)?.toIntOrNull() ?: 1
            // Captures d'écran Robolectric (ScreenCapturesTest) : -Pcaptures=true, dossier facultatif -PcapturesDir=..., -PcapturesLang=en
            findProperty("captures")?.let { v -> it.systemProperty("guidage.captures", v.toString()) }
            findProperty("capturesDir")?.let { v -> it.systemProperty("guidage.captures.dir", v.toString()) }
            // Les vraies voix naturelles (NaturalVoiceTest) : -Pvoix=/dossier/du/paquet/ouvert -PvoixMoteur=/dossier/de/libonnxruntime.so pour cet ordinateur
            findProperty("voix")?.let { v -> it.systemProperty("guidage.voix", v.toString()) }
            findProperty("voixMoteur")?.let { v -> it.systemProperty("onnxruntime.native.path", v.toString()) }
            findProperty("capturesLang")?.let { v -> it.systemProperty("guidage.captures.langue", v.toString()) }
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
                jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dguidage.manifest=" + manifest.get().asFile.path) })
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
    // Calcule les voix naturelles dans le téléphone (NaturalVoice). Microsoft, licence MIT. À partir de la 1.32, le paquet pour
    // Android envoie des statistiques à Microsoft : relire son manifeste avant de changer de version.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")
    testImplementation("junit:junit:4.13.2")
    // org.json réel pour les tests JVM (celui d'android.jar n'est qu'un squelette)
    testImplementation("org.json:json:20250517")
    // Essai sur un vrai téléphone : hors de l'application livrée
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    if (robolectric) {
        // Tests d'écran sans émulateur (Robolectric)
        testImplementation("org.robolectric:robolectric:4.18.1")
        testImplementation("androidx.test:core-ktx:1.7.0")
        testImplementation("androidx.test.ext:junit-ktx:1.3.0")
    }
}
