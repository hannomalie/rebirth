plugins {
    kotlin("jvm") version "2.2.0-RC"
    id("com.gradleup.shadow") version "9.1.0"
}

group = "org.example"
version = "1.0-SNAPSHOT"

repositories {
    mavenCentral()
    maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
}
val jomlVersion = "1.10.8"
val `joml-primitivesVersion` = "1.10.0"

dependencies {
    testImplementation(kotlin("test"))

    val osName = System.getProperty("os.name")
    val targetOs = when {
        osName == "Mac OS X" -> "macos"
        osName.startsWith("Win") -> "windows"
        osName.startsWith("Linux") -> "linux"
        else -> error("Unsupported OS: $osName")
    }

    val osArch = System.getProperty("os.arch")
    val targetArch = when (osArch) {
        "x86_64", "amd64" -> "x64"
        "aarch64" -> "arm64"
        else -> error("Unsupported arch: $osArch")
    }

    val version = "0.8.9" // or any more recent version
    val target = "${targetOs}-${targetArch}"

    implementation(kotlin("reflect"))
    implementation("org.jetbrains.skiko:skiko-awt-runtime-$target:$version")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")

    val vulkan4jEdition = "0.4.4"
    val ffmPlusVersion = "0.2.7"
    implementation("club.doki7:ffm-plus:$ffmPlusVersion")
    implementation ("club.doki7:glfw:$vulkan4jEdition")
    implementation ("club.doki7:opengl:$vulkan4jEdition")
    implementation("org.joml", "joml", jomlVersion)
    implementation("org.joml", "joml-primitives", `joml-primitivesVersion`)

    implementation(platform("org.apache.logging.log4j:log4j-bom:2.25.0"))
    implementation("org.apache.logging.log4j:log4j-api")
    implementation("org.apache.logging.log4j:log4j-core")
}

tasks.test {
    useJUnitPlatform()
}
kotlin {
    jvmToolchain(22)
    compilerOptions {
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}
tasks.jar {
    manifest {
        attributes["Main-Class"] = "org.example.MainKt"
    }
}