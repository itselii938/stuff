plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    api(libs.gdx.core)
    api(libs.gdx.freetype)
    api(libs.ktx.app)
    api(libs.ktx.graphics)
    api(libs.ktx.math)
    api(libs.ktx.collections)
    api(libs.shapedrawer)
    testImplementation(libs.junit)
}
