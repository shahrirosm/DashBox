plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.shahrirosm.dashbox.core.network"
    compileSdk = 35

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    api(libs.okhttp)
    testImplementation(libs.junit)
}
