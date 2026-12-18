import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val keystorePropsFile = rootProject.file("keystore.properties")
val keystoreProps = Properties().apply {
    if (keystorePropsFile.exists()) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}

// Stable version code. Bumps by one per F-Droid release and nothing else.
val stableVersionCode = 17

// Beta build number. Only used for the label, not for the version code.
// Example: ./gradlew :app:assembleBetaRelease -PbetaBuild=3
val betaBuild = providers.gradleProperty("betaBuild").orNull
    ?.toIntOrNull()
    ?.coerceAtLeast(1)
    ?: 1

// Stable merge preparation builds. These are still delivered over the beta channel, they just are
// not betas: they exist to get the tree ready for the stable merge.
// Example: ./gradlew :app:assembleBetaRelease -PsmpBuild=1
val smpBuild = providers.gradleProperty("smpBuild").orNull
    ?.toIntOrNull()
    ?.coerceAtLeast(1)

val channelBuildLabel = smpBuild?.let { "smp$it" } ?: "beta$betaBuild"

// The beta channel keeps its own version code. Deriving it from stableVersionCode meant a stable
// release rewound the beta sequence, so a phone on the newest smp would refuse the next beta as a
// downgrade. publish_ota.py passes the next free code in; the default here is only for a local
// hand build.
val betaVersionCodeBase = 120
val channelVersionCode = providers.gradleProperty("channelVersionCode").orNull
    ?.toIntOrNull()
    ?: (betaVersionCodeBase + betaBuild - 1)

android {
    namespace = "com.yilai.stuff"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.yilai.stuff"
        minSdk = 33
        targetSdk = 37
        versionCode = stableVersionCode
        versionName = "1.7.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        ndk {
            abiFilters += listOf("arm64-v8a")
        }
    }

    signingConfigs {
        create("betaRelease") {
            if (keystorePropsFile.exists()) {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    flavorDimensions += "channel"
    productFlavors {
        create("beta") {
            dimension = "channel"
            applicationIdSuffix = ".beta"
            versionCode = channelVersionCode
            versionNameSuffix = "-$channelBuildLabel"
            signingConfig = signingConfigs.getByName("betaRelease")
        }
        create("fdroid") {
            dimension = "channel"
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
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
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
    implementation(project(":minios"))
    // Only the beta app knows how to update itself or report anything.
    "betaImplementation"(project(":channel-beta"))

    implementation(project(":app-calculator"))
    implementation(project(":app-camera"))
    implementation(project(":app-photos"))
    implementation(project(":app-hotspot"))
    implementation(project(":app-pao"))
    implementation(project(":app-towerdefense"))
    implementation(project(":app-particles"))
    implementation(project(":app-shallowfind"))
    implementation(project(":app-che1"))
    implementation(project(":app-clock"))
    implementation(project(":app-lan"))
    implementation(project(":app-files"))
    implementation(project(":app-screentime"))
    implementation(project(":app-keyboard"))
    implementation(project(":app-appstore"))
    implementation(project(":app-sms"))
    implementation(project(":app-learn"))
    implementation(project(":app-notes"))
    implementation(project(":app-lock"))
    implementation(project(":app-music"))
    implementation(project(":app-phone"))
    implementation(project(":app-calendar"))
    implementation(project(":app-recorder"))
    implementation(project(":app-weather"))
    implementation(project(":core-vault"))
    implementation(project(":app-passwords"))
    implementation(project(":app-authenticator"))
    implementation(project(":app-email"))
    implementation(project(":app-maps"))
    implementation(project(":app-translate"))
    implementation(project(":app-feedback"))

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

// Both release assemblies: the contract is about the shipped UI, and the fdroid build is the one
// that goes to strangers. Debug loops stay fast.
tasks.matching { it.name == "assembleBetaRelease" || it.name == "assembleFdroidRelease" }.configureEach {
    dependsOn(rootProject.tasks.named("designCheck"))
}
