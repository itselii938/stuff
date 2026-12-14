plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
}

/**
 * Design contract gate. scripts/check_design.sh exits with the number of errors it found, so
 * wiring it into the release build means a drifted mini-app fails the build instead of being
 * noticed three betas later.
 */
tasks.register<Exec>("designCheck") {
    group = "verification"
    description = "Check every mini-app against the design contract"
    workingDir = rootDir
    commandLine("bash", "scripts/check_design.sh")
}
