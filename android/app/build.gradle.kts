
import java.util.Properties
import org.gradle.api.tasks.Exec

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.google.services)
    alias(libs.plugins.crashlytics)
}

/**
 * URL de la API para builds de desarrollo.
 */
val localProperties = Properties().apply {
    val archivo = rootProject.file("local.properties")
    if (archivo.exists()) {
        archivo.inputStream().use {
            load(it)
        }
    }
}

fun propiedadLocal(nombre: String, porDefecto: String): String =
    localProperties.getProperty(nombre)
        ?: providers.gradleProperty(nombre).orNull
        ?: porDefecto

val apiBaseUrlDebug = propiedadLocal(
    "shoppi.apiBaseUrl",
    "http://127.0.0.1:8080/api/",
)

// URL HTTPS del backend en producción. Se exige al compilar release.
val apiBaseUrlRelease = propiedadLocal("shoppi.apiBaseUrlRelease", "")

// Firma release: local.properties o variables de entorno (nunca al repo).
// Los nombres no deben coincidir con las propiedades de SigningConfig.
val rutaKeystore = System.getenv("SHOPPI_KEYSTORE_PATH")
    ?: propiedadLocal("shoppi.keystore.path", "")
val passKeystore = System.getenv("SHOPPI_KEYSTORE_PASSWORD")
    ?: propiedadLocal("shoppi.keystore.password", "")
val aliasClave = System.getenv("SHOPPI_KEY_ALIAS")
    ?: propiedadLocal("shoppi.key.alias", "shoppi")
val passClave = System.getenv("SHOPPI_KEY_PASSWORD")
    ?: propiedadLocal("shoppi.key.password", "")
val hayFirmaRelease = rutaKeystore.isNotBlank() &&
    passKeystore.isNotBlank() &&
    passClave.isNotBlank()

android {
    namespace = "com.shoppi"

    compileSdk {
        version = release(36) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = "com.shoppi"
        minSdk = 31
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        buildConfigField(
            "String",
            "API_BASE_URL",
            "\"http://10.0.2.2:8080/api/\""
        )
    }

    signingConfigs {
        if (hayFirmaRelease) {
            create("release") {
                storeFile = rootProject.file(rutaKeystore)
                storePassword = passKeystore
                keyAlias = aliasClave
                keyPassword = passClave
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField(
                "String",
                "API_BASE_URL",
                "\"$apiBaseUrlDebug\""
            )
        }
        release {
            // Primer release sin R8 para reducir riesgo; se puede activar después.
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = if (hayFirmaRelease) {
                signingConfigs.getByName("release")
            } else {
                null
            }
            buildConfigField(
                "String",
                "API_BASE_URL",
                "\"${apiBaseUrlRelease.ifBlank { "https://api.invalid/api/" }}\""
            )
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

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // Room: fuente de verdad local.
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)

    // Sincronización en segundo plano.
    implementation(libs.work.runtime)

    // Serialización de ítems y DTOs.
    implementation(libs.gson)

    // DAO remoto (API REST).
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.gson)

    implementation(libs.coroutines.android)

    // UI: Compose + Navigation + ViewModel + imágenes.
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.navigation.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.fragment)
    implementation(libs.coil.compose)

    // Firebase: push, imágenes, configuración remota y observabilidad.
    // El BoM fija las versiones.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.config)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.messaging)
    implementation(libs.firebase.storage)

    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
}

/**
 * Prepara el entorno de desarrollo antes de compilar/instalar el APK.
 */
val prepareDevEnvironment by tasks.registering(Exec::class) {
    group = "shoppi"
    description = "Levanta la API local y configura adb reverse para el dispositivo."

    workingDir = rootProject.projectDir
    commandLine(
        "bash",
        rootProject.file("scripts/prepare-dev.sh").absolutePath
    )

    standardOutput = System.out
    errorOutput = System.err
}

val stopDevBackend by tasks.registering(Exec::class) {
    group = "shoppi"
    description = "Detiene la API local iniciada por prepareDevEnvironment."

    workingDir = rootProject.projectDir
    commandLine(
        "bash",
        rootProject.file("scripts/stop-dev.sh").absolutePath
    )

    isIgnoreExitValue = true
}

tasks.matching {
    it.name == "assembleDebug" || it.name == "installDebug"
}.configureEach {
    dependsOn(prepareDevEnvironment)
}

/**
 * Un release sin firma o sin URL HTTPS no sirve para distribuir. Falla al
 * ejecutar assembleRelease/bundleRelease, no al configurar el proyecto.
 */
tasks.matching {
    it.name == "assembleRelease" || it.name == "bundleRelease"
}.configureEach {
    doFirst {
        require(hayFirmaRelease) {
            "Falta la firma release: definí shoppi.keystore.path, " +
                "shoppi.keystore.password, shoppi.key.alias y shoppi.key.password " +
                "en android/local.properties o las variables SHOPPI_KEYSTORE_*."
        }
        require(apiBaseUrlRelease.startsWith("https://")) {
            "Definí shoppi.apiBaseUrlRelease con la URL HTTPS de producción " +
                "(ej. https://api.tudominio.com/api/)."
        }
    }
}
