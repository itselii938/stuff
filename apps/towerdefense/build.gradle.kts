plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "com.eli.towerdefense"
    compileSdk = 37

    defaultConfig {
        minSdk = 33
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":core-hub"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    api(project(":app-towerdefense-core"))
    implementation(libs.androidx.activity.ktx)
    api(libs.gdx.backend.android)
}
