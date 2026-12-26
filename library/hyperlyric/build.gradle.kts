plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.lidesheng.hyperlyric"
    compileSdk = 37

    defaultConfig {
        minSdk = 35
    }

    buildFeatures {
        buildConfig = false
        aidl = false
    }

    buildTypes {
        create("beta") {}
        create("canary") {}
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        toolchain {
            languageVersion = JavaLanguageVersion.of(25)
        }
    }
}

java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
}

kotlin {
    jvmToolchain {
        languageVersion = JavaLanguageVersion.of(25)
    }
    compilerOptions {
        freeCompilerArgs.add("-XXLanguage:+MultiDollarInterpolation")
    }
}

dependencies {
    compileOnly(libs.libxposed.api)

    api(libs.superlyricapi)
    implementation(libs.lyricon.central)
    implementation(libs.lyricon.subscriber)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.core.ktx)
    implementation(libs.interpolator)
}
