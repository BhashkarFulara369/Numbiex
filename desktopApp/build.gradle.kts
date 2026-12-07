import org.gradle.api.tasks.Exec
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val desktopPackageVersion = "1.0.0"

dependencies {
    implementation(project(":sharedUI"))

    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.coroutinesSwing)
    implementation(libs.jserialcomm)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.client.cio)

    testImplementation(libs.kotlin.testJunit)
}

compose.desktop {
    application {
        mainClass = "org.numbiex.project.MainKt"

        buildTypes.release.proguard {
            configurationFiles.from(project.file("proguard-rules.pro"))
            optimize.set(false)
        }

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "org.numbiex.project"
            packageVersion = desktopPackageVersion
            windows {
                iconFile.set(project.file("src/main/resources/numbiex.ico"))
            }
            macOS {
                iconFile.set(project.file("src/main/resources/numbiex.icns"))
            }
            linux {
                iconFile.set(project.file("src/main/resources/numbiex.png"))
            }
        }
    }
}

tasks.register<Exec>("packageMsix") {
    group = "distribution"
    description = "Packages the Windows desktop app as an unsigned Microsoft Store MSIX."
    dependsOn("createDistributable")
    workingDir = rootProject.projectDir
    environment(
        "NUMBIEX_DESKTOP_DISTRIBUTION",
        layout.buildDirectory
            .dir("compose/binaries/main/app/org.numbiex.project")
            .get()
            .asFile.absolutePath,
    )
    environment(
        "NUMBIEX_MSIX_OUTPUT",
        layout.buildDirectory
            .file("compose/binaries/msix/Numbiex_$desktopPackageVersion.0_x64.msix")
            .get()
            .asFile.absolutePath,
    )
    environment("NUMBIEX_MSIX_VERSION", "$desktopPackageVersion.0")
    commandLine(
        "powershell.exe",
        "-NoProfile",
        "-ExecutionPolicy",
        "Bypass",
        "-File",
        project.file("package-msix.ps1").absolutePath,
    )
}
