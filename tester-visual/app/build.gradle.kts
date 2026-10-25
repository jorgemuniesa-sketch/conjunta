plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "es.carteraconjunta.tester"
    compileSdk = 37

    defaultConfig {
        applicationId = "es.carteraconjunta.tester"
        minSdk = 30
        // El mismo que Cartera conjunta.
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    lint {
        warningsAsErrors = false
        abortOnError = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // En Cartera conjunta, otras dependencias (Room, WorkManager…) suben estas librerías de AndroidX; aquí se fijan
    // las mismas versiones que allí para compilar sin conexión con la misma caché.
    constraints {
        listOf(
            "androidx.annotation:annotation:1.10.0",
            "androidx.annotation:annotation-experimental:1.5.0",
            "androidx.arch.core:core-common:2.2.0",
            "androidx.arch.core:core-runtime:2.2.0",
            "androidx.collection:collection:1.6.0",
            "androidx.collection:collection-ktx:1.6.0",
            "androidx.concurrent:concurrent-futures:1.1.0",
            "androidx.core:core-viewtree:1.0.0",
            "androidx.emoji2:emoji2:1.4.0",
            "androidx.graphics:graphics-path:1.0.1",
            "androidx.lifecycle:lifecycle-common:2.11.0",
            "androidx.lifecycle:lifecycle-runtime:2.11.0",
            "androidx.lifecycle:lifecycle-runtime-ktx:2.11.0",
            "androidx.lifecycle:lifecycle-viewmodel:2.11.0",
            "androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0",
            "androidx.lifecycle:lifecycle-viewmodel-savedstate:2.11.0",
            "androidx.navigationevent:navigationevent:1.0.0",
            "androidx.profileinstaller:profileinstaller:1.4.0",
            "androidx.savedstate:savedstate:1.4.0",
            "androidx.savedstate:savedstate-ktx:1.4.0",
            "androidx.startup:startup-runtime:1.2.0",
            "androidx.tracing:tracing:2.0.0",
            "androidx.tracing:tracing-ktx:2.0.0",
            "com.squareup.okio:okio:3.18.1",
        ).forEach { implementation(it) }
    }
}

tasks.withType<Test>().configureEach {
    testLogging { events("failed") }
}
