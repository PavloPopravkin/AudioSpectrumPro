plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android { namespace = "com.croscor.audiospectrumpro.testing" }

dependencies {
    api(project(":core:ui"))
    api(libs.junit)
    api(libs.robolectric)
    api(libs.roborazzi)
    api(libs.roborazzi.compose)
    api(libs.androidx.test.core)
    api(libs.androidx.test.junit)
    api(libs.compose.ui.test.junit4)
}
