plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android { namespace = "com.croscor.audiospectrumpro.audio" }

dependencies {
    api(project(":core:dsp"))
    api(libs.compose.runtime)
    implementation(libs.core.ktx)
    testImplementation(testFixtures(project(":core:dsp")))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
}
