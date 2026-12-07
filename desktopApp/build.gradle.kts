import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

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
            packageVersion = "1.0.0"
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
