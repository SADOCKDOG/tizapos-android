import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // El plugin clásico de Kotlin, no el Kotlin integrado de AGP.
    //
    // AGP 9 elimina `kotlin-android` y trae su propio Kotlin, que es
    // incompatible con KSP. KSP es imprescindible: lo necesitan Room y Hilt.
    // Con AGP 8.13 el comportamiento por defecto ya es este, así que no hace
    // falta poner `android.builtInKotlin=false` en gradle.properties: el valor
    // por defecto ya es el correcto. Ver docs/adr/0001-stack-tecnologico.md.
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

android {
    namespace = "es.laterraza.tpv"

    sourceSets {
        // Robolectric lee los assets fusionados de la variante, no los de src/test:
        // MigrationTestHelper necesita aquí los esquemas exportados. Solo en debug,
        // que no se distribuye; MigracionTest se excluye de las pruebas de release.
        getByName("debug").assets.srcDir("$projectDir/schemas")
        // El servidor que hace de AEAT: lo usan las pruebas del PC y las de Android.
        getByName("testDebug").java.srcDir("src/aeatLocal/java")
        getByName("androidTest").java.srcDir("src/aeatLocal/java")
    }
    compileSdk = 36

    defaultConfig {
        applicationId = "es.laterraza.tpv"
        // 26 y no 24: BLE para lectores de tarjetas y suelo de seguridad
        // razonable para una app que maneja datos fiscales y de pago.
        minSdk = 26
        targetSdk = 36
        versionCode = 2
        versionName = "0.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // La firma de release se lee de keystore.properties (raíz, fuera de git; ver
    // keystore.properties.example). Sin ese fichero, release sale sin firmar y
    // las pruebas siguen funcionando en cualquier equipo.
    val firma = rootProject.file("keystore.properties").takeIf { it.isFile }?.let { f ->
        Properties().apply { f.inputStream().use(::load) }
    }
    signingConfigs {
        if (firma != null) {
            create("release") {
                storeFile = rootProject.file(firma.getProperty("storeFile"))
                storePassword = firma.getProperty("storePassword")
                keyAlias = firma.getProperty("keyAlias")
                keyPassword = firma.getProperty("keyPassword")
            }
        }
    }

    // Claves del sandbox de SumUp: solo en debug, de local.properties (fuera de git). Vacías si faltan.
    val local = rootProject.file("local.properties").takeIf { it.isFile }?.let { f ->
        Properties().apply { f.inputStream().use(::load) }
    }
    fun sumUp(clave: String): String = (local?.getProperty(clave) ?: "").substringBefore(" #").trim()
        .replace("\\", "\\\\").replace("\"", "\\\"")

    buildTypes {
        release {
            if (firma != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "SUMUP_API_KEY", "\"${sumUp("sumup.apiKey")}\"")
            buildConfigField("String", "SUMUP_MERCHANT_CODE", "\"${sumUp("sumup.merchantCode")}\"")
            buildConfigField("String", "SUMUP_READER_ID", "\"${sumUp("sumup.readerId")}\"")
        }
    }

    // Netty y BouncyCastle traen ficheros META-INF repetidos que no hacen falta en el APK.
    packaging {
        resources {
            excludes += setOf(
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties",
                "META-INF/DEPENDENCIES",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Bloque clásico de Kotlin, disponible porque se usa el plugin
    // kotlin-android en lugar del Kotlin integrado de AGP.
    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        // BuildConfig.VERSION_CODE y VERSION_NAME para el actualizador de la entrega 5.
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
        // Robolectric necesita el manifiesto y los recursos fusionados.
        unitTests.isIncludeAndroidResources = true
    }
}

tasks.withType<Test>().configureEach {
    if (name == "testReleaseUnitTest") filter.excludeTestsMatching("*MigracionTest")
}

ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
    arg("room.incremental", "true")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // Cifrado del fichero de base de datos. Ver PassphraseManager.kt.
    implementation(libs.sqlcipher.android)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)

    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    // Proveedor genérico XSD 1.0; Android aporta las interfaces JAXP/SAX/DOM.
    implementation(libs.xerces.impl) {
        exclude(group = "xml-apis", module = "xml-apis")
    }
    // R8 comprueba también las rutas opcionales StAX/DOM de Xerces. El validador
    // usa solo SAX/Stream/LSInput; las API de referencia no se empaquetan.
    compileOnly(libs.xml.apis)

    // Comanderas (fase 3): servidor en el Core, cliente en el móvil, certificado y QR.
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.content.negotiation)
    implementation(libs.ktor.server.status.pages)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.android)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.bouncycastle.bcpkix)
    implementation(libs.zxing.core)
    implementation(libs.play.services.code.scanner)
    testImplementation(libs.ktor.server.test.host)

    testImplementation(libs.junit)
    androidTestImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)

    // Room en la JVM, sin emulador. Ver docs/adr/0001-stack-tecnologico.md.
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.androidx.test.core)
    // Pruebas de pantallas Compose en la JVM (Robolectric), sin emulador.
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
}
