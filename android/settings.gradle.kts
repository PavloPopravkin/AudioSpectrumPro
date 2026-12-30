pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories { google(); mavenCentral() }
}
rootProject.name = "AudioSpectrumPro"
include(":app")
include(":core:dsp", ":core:audio", ":core:data", ":core:ui", ":core:testing")
include(":feature:spectrum", ":feature:levels", ":feature:room", ":feature:tuner", ":feature:generator", ":feature:settings")
