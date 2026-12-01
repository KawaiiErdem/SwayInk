import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.compose")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")

    testImplementation("junit:junit:4.13.2")
}

val windowsNativeLibs by configurations.creating {
    isCanBeResolved = true
    isCanBeConsumed = false
    isTransitive = false
}

dependencies {
    windowsNativeLibs(compose.desktop.windows_x64)
    windowsNativeLibs("org.jetbrains.skiko:skiko-awt-runtime-windows-x64:0.8.18")
}

tasks.register<Jar>("packageWindowsUberJar") {
    group = "compose desktop"
    description = "Packages a Windows x64 runnable UberJAR including Skiko Windows natives"
    dependsOn(tasks.named("jar"))
    archiveFileName.set("SwayInk-windows-x64-1.2.0.jar")
    destinationDirectory.set(layout.buildDirectory.dir("compose/jars"))
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    manifest {
        attributes["Main-Class"] = "com.swayink.studio.desktop.MainKt"
    }
    from(zipTree(tasks.named<Jar>("jar").flatMap { it.archiveFile }))
    from({
        val baseDeps = configurations.runtimeClasspath.get()
            .filterNot { it.name.contains("skiko-awt-runtime-linux") || it.name.contains("desktop-jvm-linux") }
        (baseDeps + windowsNativeLibs.resolve()).map { if (it.isDirectory) it else zipTree(it) }
    })
    exclude(
        "META-INF/*.SF",
        "META-INF/*.DSA",
        "META-INF/*.RSA",
        "META-INF/MANIFEST.MF",
        "META-INF/versions/*/module-info.class",
        "module-info.class"
    )
}

compose.desktop {
    application {
        mainClass = "com.swayink.studio.desktop.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Deb, TargetFormat.Msi, TargetFormat.Exe)
            packageName = "SwayInk"
            packageVersion = "1.2.0"
            description = "SwayInk Animated Drawing & Motion Studio"
            vendor = "SwayInk Studio"
        }
    }
}
