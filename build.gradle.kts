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

/**
 * Gate it. Registering the task alone was the whole problem: nothing depended on it, so the
 * contract only held when someone remembered to run the script by hand.
 *
 * Both release assemblies wait for it, which is where a drifted mini-app would otherwise ship.
 * Debug assemblies do not, because the check spawns a grep pass over every mini-app and costs
 * about ten seconds, which is most of a no-op incremental build.
 */
tasks.matching { it.name == "check" }.configureEach { dependsOn("designCheck") }
