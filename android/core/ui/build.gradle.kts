plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
}

android { namespace = "com.croscor.audiospectrumpro.ui" }

dependencies {
    api(platform(libs.compose.bom))
    api(project(":core:dsp"))
    api(project(":core:audio"))
    api(project(":core:data"))
    api(libs.compose.foundation)
    api(libs.compose.material3)
    api(libs.activity.compose)
    implementation(libs.appcompat)
    implementation(libs.core.ktx)
    testImplementation(project(":core:testing"))
    debugImplementation(libs.compose.ui.test.manifest)
}

/** The texts of the app are made from the `.strings` files of the iPhone app: a change on one side only must not pass. */
val checkStrings = tasks.register<Exec>("checkStrings") {
    val tools = rootProject.layout.projectDirectory.dir("../tools")
    commandLine("python3", tools.file("strings2android.py").asFile.path, "--check")
}
tasks.matching { it.name == "test" || it.name == "check" }.configureEach { dependsOn(checkStrings) }
