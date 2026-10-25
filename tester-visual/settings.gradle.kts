// «Tester visual»: proyecto aparte del de Cartera conjunta. No se incluye en el settings.gradle.kts del repo,
// así que la CI de Cartera conjunta no lo ve.
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "tester-visual"
include(":app")
