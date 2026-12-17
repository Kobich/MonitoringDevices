import org.gradle.api.file.FileSystemOperations
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.engboost.monitoringdevices.flipper"
    compileSdk { version = release(36) }
    defaultConfig { minSdk = 36 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// Use the kit's API and transport without its UI or Android 17 GATT overload.
// GattConnection36.kt supplies the same internal function on the host's SDK.
abstract class PrepareFlipperSources : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceRoot: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val files: FileSystemOperations

    @TaskAction
    fun prepare() {
        files.sync {
            from(sourceRoot)
            include("dev/flipper/api/**/*.kt", "dev/flipper/internal/**/*.kt")
            exclude("dev/flipper/internal/ble/GattConnection.kt")
            into(outputDir)
        }
    }
}

val kitSources = rootProject.layout.projectDirectory.dir("vendor/FlipperZeroKit/flipper/src/main/kotlin")
androidComponents.onVariants { variant ->
    val prepare = tasks.register<PrepareFlipperSources>("prepareFlipper${variant.name.replaceFirstChar { it.uppercase() }}Sources") {
        sourceRoot.set(kitSources)
    }
    checkNotNull(variant.sources.kotlin).addGeneratedSourceDirectory(prepare, PrepareFlipperSources::outputDir)
}

dependencies {
    api(project(":core:flipper-proto"))
    implementation(libs.androidx.core.ktx)
    api("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
}
