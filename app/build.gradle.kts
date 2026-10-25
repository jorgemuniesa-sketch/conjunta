plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// La firma de las versiones publicadas llega de los secretos de GitHub Actions (ver CLAUDE.md).
// Sin ellos (PR, compilaciones en local) la versión release queda sin firmar.
val firma = System.getenv("ANDROID_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }

android {
    namespace = "es.carteraconjunta.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "es.carteraconjunta.app"
        minSdk = 30
        targetSdk = 37
        // Cada publicación de CI sube el número para que Android acepte instalarla encima.
        versionCode = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionName = "1.0.${versionCode}"
    }

    signingConfigs {
        if (firma != null) {
            create("publicacion") {
                storeFile = file(firma)
                storePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ANDROID_KEY_ALIAS")
                keyPassword = System.getenv("ANDROID_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        // La versión de pruebas se instala aparte de la de verdad (otro paquete, otro nombre y otra firma): sirve para
        // probar en el móvil con datos inventados (`herramientas/probar-movil.md`) sin tocar la app ni sus datos.
        debug {
            applicationIdSuffix = ".prueba"
            versionNameSuffix = "-prueba"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (firma != null) signingConfig = signingConfigs.getByName("publicacion")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    // Los esquemas exportados de Room van en los assets de debug para que MigrationTestHelper los lea en las pruebas.
    sourceSets {
        getByName("debug").assets.directories.add("$projectDir/schemas")
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
        // Las mismas comprobaciones ya pasan en lintDebug, en CI y antes de cada PR: compilar la versión que se publica
        // no las repite (lintVitalRelease).
        checkReleaseBuilds = false
    }
}

kotlin {
    jvmToolchain(17)
}

// El esquema de cada versión de la base de datos se guarda en el repo para probar las migraciones.
room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.work.runtime)
    implementation(libs.play.services.nearby)
    implementation(libs.okhttp)
    ksp(libs.androidx.room.compiler)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui.tooling.preview)
    debugImplementation(libs.androidx.compose.ui.tooling)
    // Solo para las pruebas de pantallas: declara la actividad vacía en la que createComposeRule pinta. No va en la APK publicada.
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    // Robolectric: pruebas de Room y de las migraciones en la JVM, sin emulador (también en CI).
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.okhttp.mockwebserver)
    // Pruebas de pantallas de Compose en la JVM con Robolectric (navegación entre pantallas).
    testImplementation(libs.androidx.compose.ui.test.junit4)
}

// La prueba de estabilidad recorre todas las pantallas con tres juegos de datos y es casi la mitad del tiempo de las
// pruebas de la app: solo corre con ESTABILIDAD=1 (CI la pasa en un paso aparte cuando el PR cambia app/src/main). Ver
// herramientas/ci-local.sh.
val conEstabilidad = System.getenv("ESTABILIDAD") == "1"

// Cada prueba que empieza y cada una que falla, en la salida: si una se cuelga en CI, la última «STARTED» dice cuál.
tasks.withType<Test>().configureEach {
    testLogging { events("started", "failed") }
    // Con y sin ella no es el mismo resultado: cambiar la variable vuelve a ejecutar las pruebas.
    inputs.property("estabilidad", conEstabilidad)
    if (!conEstabilidad) filter.excludeTestsMatching("es.carteraconjunta.app.estabilidad.EstabilidadTest")
}
