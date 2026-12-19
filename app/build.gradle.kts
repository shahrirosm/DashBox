plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "app.shahrirosm.dashbox"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.shahrirosm.dashbox"
        minSdk = 24
        targetSdk = 34
        versionCode = 9
        versionName = "0.4.4-tw"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        getByName("debug") {
            enableV1Signing = true
            enableV2Signing = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "src/main/keepRules/rules.keep"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:network"))
    implementation(project(":core:lyrics"))
    implementation(project(":core:media"))
    implementation(project(":core:mcu"))
    implementation(project(":feature:media-ui"))
    implementation(project(":feature:radio-ui"))
    implementation(project(":feature:dashboard-ui"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
}
