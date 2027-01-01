plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.croscor.audiospectrumpro"
    compileSdk { version = release(37) { minorApiLevel = 2 } }
    defaultConfig {
        applicationId = "com.croscor.audiospectrumpro"
        minSdk = 26
        targetSdk = 37
        // A build for people brings its own number: -PversionCode=<year, day of the year, hour, minute>.
        versionCode = providers.gradleProperty("versionCode").getOrElse("1").toInt()
        versionName = "2.0.1"
        // Not in the source: this repository is public. See gradle.properties.
        for ((field, property) in listOf("STATISTICS_ENDPOINT" to "analytics.endpoint", "STATISTICS_WEBSITE" to "analytics.website")) {
            buildConfigField("String", field, "\"${providers.gradleProperty(property).getOrElse("")}\"")
        }
    }
    buildTypes {
        release { isMinifyEnabled = true; isShrinkResources = true; proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt")) }
    }
    buildFeatures { compose = true; buildConfig = true }
    // The language can be changed inside the app, so the store must not leave the others out.
    bundle { language { enableSplit = false } }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}

dependencies {
    implementation(project(":core:ui"))
    for (feature in listOf("spectrum", "levels", "room", "tuner", "generator", "settings")) implementation(project(":feature:$feature"))
    implementation(libs.appcompat)
    implementation(libs.core.ktx)
    testImplementation(project(":core:testing"))
    testImplementation(testFixtures(project(":core:dsp")))
    debugImplementation(libs.compose.ui.test.manifest)
}
