pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Use Google's Maven Central mirror as the sole Central source to avoid falling back
        // to rate-limited repo.maven.apache.org (HTTP 429).
        maven { url = uri("https://maven-central.storage-download.googleapis.com/maven2/") }
        maven { url = uri("https://jitpack.io") }
    }
}
rootProject.name = "JARVIS-AI-Ultimate"
include(":app")
