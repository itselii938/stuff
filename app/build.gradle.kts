plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.yilai.stuff"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.yilai.stuff"
        minSdk = 33
        targetSdk = 37
        versionCode = 15
        versionName = "1.5.15"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += setOf(
                "/META-INF/{AL2.0,LGPL2.1}",
                "META-INF/DEPENDENCIES",
                "META-INF/INDEX.LIST",
                "META-INF/io.netty.versions.properties"
            )
            pickFirsts += setOf(
                "META-INF/MANIFEST.MF",
                "META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            )
        }
        jniLibs {
            pickFirsts += setOf("**/*.so")
        }
    }
}

dependencies {
    implementation(project(":core-hub"))
    implementation(project(":feature-launcher"))

    implementation(project(":app-calculator"))
    implementation(project(":app-camera"))
    implementation(project(":app-photos"))
    implementation(project(":app-translate"))
    implementation(project(":app-hotspot"))
    implementation(project(":app-pao"))
    implementation(project(":app-blooket-td2"))
    implementation(project(":app-towerdefense"))
    implementation(project(":app-particles"))
    implementation(project(":app-shallowseek"))
    implementation(project(":app-che1"))
    implementation(project(":app-clock"))
    implementation(project(":app-lan"))
    implementation(project(":app-files"))
    implementation(project(":app-screentime"))
    implementation(project(":app-keyboard"))
    implementation(project(":app-revenge"))
    implementation(project(":app-appstore"))
    implementation(project(":app-worker"))
    implementation(project(":app-sms"))
    implementation(project(":app-notes"))
    implementation(project(":app-lock"))
    implementation(project(":app-music"))
    implementation(project(":app-phone"))
    implementation(project(":app-calendar"))
    implementation(project(":app-recorder"))
    implementation(project(":app-weather"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.material3)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.espresso.intents)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(platform(libs.androidx.compose.bom))
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
