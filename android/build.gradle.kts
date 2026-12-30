import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import com.android.build.api.dsl.TestOptions

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

val catalog = libs

/** Robolectric draws with the real graphics code of Android; pictures land in `android/shots/<area>`. */
fun TestOptions.forPictures(project: Project) {
    // The tests of the app make the pictures of the base.
    val area = if (project.name == "app") "base" else project.name
    val shots = rootProject.layout.projectDirectory.dir("shots/$area")
    // See StorePictures.kt.
    val store = project.providers.gradleProperty("store.pictures").orNull?.let { project.rootProject.file(it) }
    val languages = project.rootProject.file("../AppStore/listing/texts").list().orEmpty().map { it.removeSuffix(".json") }.sorted()
    unitTests {
        isIncludeAndroidResources = true
        all {
            it.maxHeapSize = "3g"
            it.systemProperty("robolectric.graphicsMode", "NATIVE")
            it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            // The system images, for the same reason as in settings.gradle.kts.
            it.systemProperty("robolectric.dependency.repo.id", "MavenCentralCopy")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
            it.systemProperty("roborazzi.test.record", "true")
            it.systemProperty("shots.dir", shots.asFile.path)
            it.outputs.dir(shots)
            if (store == null) it.exclude("**/*StorePictures*") else {
                it.include("**/*StorePictures*")
                it.systemProperty("store.pictures", store.path)
                it.systemProperty("store.languages", (project.providers.gradleProperty("store.languages").orNull ?: languages.joinToString(",")))
                it.outputs.dir(store)
            }
        }
    }
}

// What every Android module has in common, so that the build file of a module says only what is its own.
subprojects {
    plugins.withId("com.android.library") {
        extensions.configure<LibraryExtension> {
            compileSdk { version = release(37) { minorApiLevel = 2 } }
            defaultConfig {
                minSdk = 26
                testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            testOptions.forPictures(this@subprojects)
            lint.ignoreTestSources = true
        }
    }
    plugins.withId("com.android.application") {
        extensions.configure<ApplicationExtension> {
            testOptions.forPictures(this@subprojects)
            lint.ignoreTestSources = true
        }
    }
    plugins.withId(catalog.plugins.kotlin.compose.get().pluginId) {
        dependencies.add("implementation", dependencies.platform(catalog.compose.bom))
    }
    // A feature is built from the shared modules and nothing else: its build file has two lines.
    if (path.startsWith(":feature:")) {
        plugins.withId("com.android.library") {
            dependencies.add("implementation", project(":core:ui"))
            dependencies.add("testImplementation", project(":core:testing"))
            dependencies.add("testImplementation", dependencies.testFixtures(project(":core:dsp")))
            dependencies.add("debugImplementation", catalog.compose.ui.test.manifest)
            // For what only a real Android can do, such as decoding. The walk runs them in its emulators.
            dependencies.add("androidTestImplementation", catalog.androidx.test.runner)
            dependencies.add("androidTestImplementation", catalog.androidx.test.junit)
        }
    }
}
