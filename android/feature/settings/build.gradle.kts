plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android { namespace = "com.croscor.audiospectrumpro.settings" }

dependencies { implementation(libs.core.ktx) }
