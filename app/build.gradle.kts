import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.popcat19.thorutil"
    compileSdk = 35
    buildToolsVersion = "35.0.0"
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "dev.popcat19.thorutil"
        minSdk = 33
        targetSdk = 35
        versionCode = 19
        versionName = "0.7.0"
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        // CI passes the key via env; local builds read ~/key/thorutil-release.properties.
        val env = System.getenv()
        val releaseProps = file("${env["HOME"]}/key/thorutil-release.properties")
        val props = Properties().apply { if (releaseProps.exists()) load(releaseProps.inputStream()) }
        fun key(name: String, envName: String): String? = env[envName] ?: props.getProperty(name)
        val store = key("storeFile", "THORUTIL_KEYSTORE")
        if (store != null) {
            create("release") {
                storeFile = file(store)
                storePassword = key("storePassword", "THORUTIL_STORE_PASSWORD")
                keyAlias = key("keyAlias", "THORUTIL_KEY_ALIAS")
                keyPassword = key("keyPassword", "THORUTIL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions.unitTests.isIncludeAndroidResources = true

    buildFeatures {
        compose = true
    }

    packaging {
        jniLibs.useLegacyPackaging = true
    }
}

dependencies {
    implementation("com.google.code.gson:gson:2.11.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation(platform("androidx.compose:compose-bom:2024.11.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// The daemon is a static musl binary, packaged as a "lib" so it is extracted executable.
val daemonOut = layout.buildDirectory.dir("generated/daemon")

fun daemonTask(name: String, src: String, lib: String) = tasks.register<Exec>(name) {
    val srcFile = rootProject.file("daemon/$src")
    val out = daemonOut.map { it.file("arm64-v8a/$lib") }
    inputs.file(srcFile)
    outputs.file(out)
    doFirst { out.get().asFile.parentFile.mkdirs() }
    commandLine(
        "zig", "cc", "-target", "aarch64-linux-musl", "-static", "-Wall", "-Wextra", "-Werror", "-O2", "-s",
        "-o", out.get().asFile.absolutePath, srcFile.absolutePath,
    )
}

val mouseBindings = rootProject.file("daemon/mouse-bindings.def")
val generatedMouseBindings = layout.buildDirectory.dir("generated/mouse_bindings")
val generateMouseBindings = tasks.register("generateMouseBindings") {
    inputs.file(mouseBindings)
    outputs.dir(generatedMouseBindings)
    doLast {
        val bindings = mouseBindings.readLines().filter { it.startsWith("MOUSE_BINDING(") }.map { line ->
            val fields = line.removePrefix("MOUSE_BINDING(").removeSuffix(")").split(",").map(String::trim)
            require(fields.size == 5) { "Invalid mouse binding: $line" }
            "    ${fields[2]}(KeyEvent.KEYCODE_${fields[1]})"
        }
        require(bindings.isNotEmpty())
        generatedMouseBindings.get().file("dev/popcat19/thorutil/MouseBinding.kt").asFile.apply {
            parentFile.mkdirs()
            writeText("""
                |package dev.popcat19.thorutil
                |
                |import android.view.KeyEvent
                |
                |internal enum class MouseBinding(val keyCode: Int) {
                |${bindings.joinToString(",\n|")};
                |
                |    companion object {
                |        fun fromKey(code: Int): MouseBinding? = entries.firstOrNull { it.keyCode == code }
                |    }
                |}
            """.trimMargin() + "\n")
        }
    }
}

// Compile just the relative touch view for the permission-free Wayland companion.
tasks.register<JavaExec>("compileWaylandTrackpad") {
    dependsOn(generateMouseBindings)
    val sources = fileTree("src/main/java/dev/popcat19/thorutil/trackpad") {
        include("trackpad-gesture.kt", "trackpad-tap.kt", "trackpad-touch-view.kt")
    } + fileTree(generatedMouseBindings) { include("**/MouseBinding.kt") }
    val compiler = configurations.getByName("kotlinCompilerClasspath")
    val platform = android.sdkDirectory.resolve("platforms/android-35/android.jar")
    val out = layout.buildDirectory.dir("wayland_trackpad").get().asFile
    inputs.files(sources, platform)
    outputs.dir(out)
    classpath = compiler
    mainClass.set("org.jetbrains.kotlin.cli.jvm.K2JVMCompiler")
    doFirst {
        out.mkdirs()
        val stdlib = compiler.single { it.name.startsWith("kotlin-stdlib-") }
        stdlib.copyTo(out.resolve("stdlib.jar"), overwrite = true)
        args("-Werror", "-no-reflect", "-no-stdlib", "-jvm-target", "11",
            "-classpath", files(platform, stdlib).asPath, "-d", out.resolve("trackpad.jar"))
        args(sources.files)
    }
}

val buildDaemon = daemonTask("buildDaemon", "thor-mouse.c", "libthormouse.so").apply {
    configure { inputs.file(mouseBindings) }
}
val buildFan = daemonTask("buildFan", "thor-fan.c", "libthorfan.so")
val buildPerf = daemonTask("buildPerf", "thor-perf.c", "libthorperf.so")

// The SDM client must link Android's bionic and load the vendor display library.
val buildGamma = tasks.register<Exec>("buildGamma") {
    val src = rootProject.file("daemon/thor-gamma.c")
    val host = if (System.getProperty("os.name").startsWith("Mac")) "darwin-x86_64" else "linux-x86_64"
    val clang = android.sdkDirectory.resolve("ndk/${android.ndkVersion}/toolchains/llvm/prebuilt/$host/bin/clang")
    val out = daemonOut.get().file("arm64-v8a/libthorgamma.so").asFile
    inputs.file(src)
    inputs.property("compiler", clang.absolutePath)
    outputs.file(out)
    doFirst { out.parentFile.mkdirs() }
    commandLine(clang, "--target=aarch64-linux-android33", "-Wall", "-Wextra", "-Werror", "-O2", "-s", "-o", out, src, "-ldl")
}

android.sourceSets.getByName("main").jniLibs.srcDir(daemonOut)
kotlin.sourceSets.getByName("main").kotlin.srcDir(generateMouseBindings)

tasks.named("preBuild") { dependsOn(buildDaemon, buildFan, buildPerf, buildGamma, generateMouseBindings) }

apply(from = rootProject.file("gradle/pmd-controls.gradle"))
kotlin.sourceSets.getByName("main").kotlin.srcDir("src/features")
apply(from = rootProject.file("gradle/features.gradle"))
