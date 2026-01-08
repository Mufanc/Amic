import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.agp.app)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.hiddenapi.refine)
    alias(libs.plugins.ksp)
    alias(libs.plugins.aproc)
}

val cfgMinSdkVersion: Int by rootProject.extra
val cfgTargetSdkVersion: Int by rootProject.extra
val cfgCompileSdkVersion: Int by rootProject.extra
val cfgSourceCompatibility: JavaVersion by rootProject.extra
val cfgTargetCompatibility: JavaVersion by rootProject.extra
val cfgKotlinJvmTarget: JvmTarget by rootProject.extra
val cfgNdkVersion: String by rootProject.extra

android {
    namespace = "xyz.mufanc.amic"
    compileSdk = cfgCompileSdkVersion
    ndkVersion = cfgNdkVersion

    defaultConfig {
        applicationId = "xyz.mufanc.amic"
        minSdk = cfgMinSdkVersion
        targetSdk = cfgTargetSdkVersion
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles("proguard-rules.pro")
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = cfgSourceCompatibility
        targetCompatibility = cfgTargetCompatibility
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(cfgKotlinJvmTarget)
    }
}

dependencies {
    compileOnly(project(":hiddenapi"))
    implementation(libs.core.ktx)
    implementation(libs.hiddenapi.runtime)
    implementation(libs.picocli)
}