import java.io.File
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

abstract class SyncRhineAssetsTask : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceFiles: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun sync() {
        val out = outputDir.get().asFile
        out.deleteRecursively()
        out.mkdirs()
        for (file in sourceFiles.files) {
            if (file.isFile) {
                file.copyTo(File(out, file.name), overwrite = true)
            }
        }
    }
}

// Kotlin 工程已提到仓库根：共享资源与签名密钥就在 rootProject 目录本身。
val repoRoot = rootProject.projectDir
val sharedResourcesDir = File(repoRoot, "output/android-resources")

val syncRhineAssets = tasks.register<SyncRhineAssetsTask>("syncRhineAssets") {
    sourceFiles.from(
        fileTree(sharedResourcesDir) {
            include(
                "archive-cassette.bin",
                "archive-cassette-indices.bin",
                "archive-cassette.json",
                "archive-baked-surface.bin",
                "archive-baked-surface-hi.bin",
                "archive-baked-light.bin",
                "archive-baked-normal.bin",
                "glass/glass-cassette.bin",
                "glass/glass-cassette-indices.bin",
                "glass/glass-cassette.json",
                "glass/glass-surface.png",
                "slots.json",
                "boot-lettering-art.json",
                "boot-tracks.json",
                // light 字重全项目零引用（RhineFonts 只用 regular/demibold/bold），不再打包。
                "RhineMiSans-regular.otf",
                "RhineMiSans-demibold.otf",
                "RhineMiSans-bold.otf",
            )
        },
    )
    outputDir.set(layout.buildDirectory.dir("generated/rhineAssets"))
    doFirst {
        require(sharedResourcesDir.exists()) {
            "Missing shared resources at ${sharedResourcesDir.absolutePath}."
        }
    }
}

android {
    namespace = "rhine.music.database.kotlin"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.rmdkotlin.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 159
        versionName = "V4.7"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    val ksFile = File(repoRoot, "RMDKOTLIN-release.key")
    val ksPassFile = File(repoRoot, "RMDKOTLIN-release.key.password.key")
    signingConfigs {
        if (ksFile.exists() && ksPassFile.exists()) {
            create("rmdKotlinRelease") {
                val pass = ksPassFile.readText(Charsets.UTF_8).trim()
                storeFile = ksFile
                storeType = "PKCS12"
                storePassword = pass
                keyAlias = "rmdkotlin-release"
                keyPassword = pass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfigs.findByName("rmdKotlinRelease")?.let {
                signingConfig = it
            }
        }
        debug {
            signingConfigs.findByName("rmdKotlinRelease")?.let {
                signingConfig = it
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    androidResources {
        // 只保留必须原样存储的格式：
        //  - wav：UiSoundFeedback 走 AssetManager.openFd + SoundPool，要求未压缩；
        //  - otf：Typeface.createFromAsset 对压缩字体不保证可用。
        // .bin 图集全部经 assets.open().readBytes() 流式读入，可安全压缩——它们几乎全是
        // 重复/平滑数据，zlib 后只有原大小的 1~2%（surface-hi 21.3MB → 0.32MB）。
        noCompress += listOf("otf", "wav")
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(
            syncRhineAssets,
            SyncRhineAssetsTask::outputDir,
        )
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.10.1")

    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
