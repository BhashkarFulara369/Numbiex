import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    implementation(project(":sharedUI"))

    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodelCompose)
    implementation(libs.ktor.client.android)
    testImplementation(libs.kotlin.testJunit)
    testImplementation(libs.ktor.client.mock)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

android {
    namespace = "org.numbiex.project"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "org.numbiex.project"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
        buildConfigField("String", "NUMBIEX_SUPABASE_URL", asJavaString(providers.environmentVariable("NUMBIEX_SUPABASE_URL").orElse("").get()))
        buildConfigField("String", "NUMBIEX_SUPABASE_ANON_KEY", asJavaString(providers.environmentVariable("NUMBIEX_SUPABASE_ANON_KEY").orElse("").get()))
        buildConfigField("String", "NUMBIEX_SHARE_VIEWER_URL", asJavaString(providers.environmentVariable("NUMBIEX_SHARE_VIEWER_URL").orElse("").get()))
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

fun asJavaString(value: String) = "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""
