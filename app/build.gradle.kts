import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Signature : variables d'environnement (CI) ou keystore.properties (local, jamais versionné).
val local = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun secret(env: String, key: String): String? = System.getenv(env)?.takeIf { it.isNotBlank() } ?: local.getProperty(key)
val store = secret("JOYNIXSCRIBE_STORE_FILE", "storeFile")

android {
    // L'espace de noms et l'identifiant ne changent pas : la mise à jour se fait par-dessus
    // JoynixScribe 3.x, en gardant les réglages, les clés API et les services déjà autorisés.
    namespace = "com.botillon.flowscribe"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

    defaultConfig {
        applicationId = "com.botillon.flowscribe"
        minSdk = 28
        targetSdk = 36
        versionCode = 40005
        versionName = "4.0.0-beta.5"
    }

    signingConfigs {
        if (store != null) create("own") {
            storeFile = rootProject.file(store)
            storePassword = secret("JOYNIXSCRIBE_STORE_PASSWORD", "storePassword")
            keyAlias = secret("JOYNIXSCRIBE_KEY_ALIAS", "keyAlias")
            keyPassword = secret("JOYNIXSCRIBE_KEY_PASSWORD", "keyPassword")
        }
    }

    flavorDimensions += "android"
    productFlavors {
        create("universal") {
            dimension = "android"
            buildConfigField("String", "ASSET", "\"android-universal\"")
        }
        create("modern") {
            dimension = "android"
            minSdk = 31
            ndk { abiFilters += listOf("arm64-v8a", "x86_64") }
            buildConfigField("String", "ASSET", "\"android-12-17\"")
        }
        create("legacy") {
            dimension = "android"
            buildConfigField("String", "ASSET", "\"android-9-11\"")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("own") ?: signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug { applicationIdSuffix = ".debug" }
    }

    buildFeatures {
        compose = true
        buildConfig = true
        aidl = true
    }
    androidResources { generateLocaleConfig = true }
    bundle { language { enableSplit = false } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    kotlin {
        jvmToolchain(21)
        compilerOptions {
            freeCompilerArgs.addAll(
                "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
                "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
                "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi",
            )
        }
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/INDEX.LIST", "/META-INF/DEPENDENCIES", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF")
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

androidComponents {
    // Les vieux téléphones n'ont pas la puissance d'un modèle local : APK allégé.
    onVariants(selector().withFlavor("android" to "legacy")) {
        it.packaging.jniLibs.excludes.add("**/libhearing*.so")
    }
}

dependencies {
    implementation(project(":hearing"))
    implementation(platform(libs.compose.bom))
    implementation(libs.core.ktx)
    implementation(libs.splashscreen)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.viewmodel)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.icons)
    implementation(libs.datastore)
    implementation(libs.security.crypto)
    implementation(libs.okhttp)
    implementation(libs.serialization.json)
    implementation(libs.coroutines)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    implementation(libs.libadb)
    implementation(libs.conscrypt)
    implementation(libs.bcpkix)
    implementation(libs.bcprov)
    implementation(libs.hiddenapibypass)
    testImplementation(libs.junit)
}
