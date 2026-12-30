pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        // Robolectric brings files of 150 to 200 MB, and Maven Central refuses them to busy build machines (429).
        // This is the copy of Maven Central that Google keeps.
        exclusiveContent {
            forRepository { maven("https://maven-central.storage-download.googleapis.com/maven2/") { name = "MavenCentralCopy" } }
            filter { includeGroup("org.robolectric") }
        }
        google()
        mavenCentral()
    }
}
rootProject.name = "AudioSpectrumPro"
include(":app")
include(":core:dsp", ":core:audio", ":core:data", ":core:ui", ":core:testing")
include(":feature:spectrum", ":feature:levels", ":feature:room", ":feature:tuner", ":feature:generator", ":feature:settings")
