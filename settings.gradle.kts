pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "Stuff"

include(":app")
include(":core-hub")
include(":minios")
include(":miniapp-kit")
include(":channel-beta")

include(":app-calculator")
project(":app-calculator").projectDir = file("apps/calculator")
include(":app-camera")
project(":app-camera").projectDir = file("apps/camera")
include(":app-photos")
project(":app-photos").projectDir = file("apps/photos")
include(":app-whisper")
project(":app-whisper").projectDir = file("apps/whisper")
include(":app-hotspot")
project(":app-hotspot").projectDir = file("apps/hotspot")
include(":app-pao")
project(":app-pao").projectDir = file("apps/pao")
include(":app-towerdefense-core")
project(":app-towerdefense-core").projectDir = file("apps/towerdefense-core")
include(":app-towerdefense")
project(":app-towerdefense").projectDir = file("apps/towerdefense")
include(":app-particles")
project(":app-particles").projectDir = file("apps/particles")
include(":app-shallowfind")
project(":app-shallowfind").projectDir = file("apps/shallowfind")
include(":app-che1-shared")
project(":app-che1-shared").projectDir = file("apps/che1-shared")
include(":app-che1")
project(":app-che1").projectDir = file("apps/che1")
include(":app-clock")
project(":app-clock").projectDir = file("apps/clock")
include(":app-lan")
project(":app-lan").projectDir = file("apps/lan")
include(":app-files")
project(":app-files").projectDir = file("apps/files")
include(":app-screentime")
project(":app-screentime").projectDir = file("apps/screentime")
include(":app-keyboard")
project(":app-keyboard").projectDir = file("apps/keyboard")
include(":app-appstore")
project(":app-appstore").projectDir = file("apps/appstore")
include(":app-sms")
project(":app-sms").projectDir = file("apps/sms")
include(":app-learn")
project(":app-learn").projectDir = file("apps/learn")
include(":app-notes")
project(":app-notes").projectDir = file("apps/notes")
include(":app-lock")
project(":app-lock").projectDir = file("apps/lock")
include(":app-music")
project(":app-music").projectDir = file("apps/music")
include(":app-phone")
project(":app-phone").projectDir = file("apps/phone")
include(":app-calendar")
project(":app-calendar").projectDir = file("apps/calendar")
include(":app-recorder")
project(":app-recorder").projectDir = file("apps/recorder")
include(":app-weather")
project(":app-weather").projectDir = file("apps/weather")
include(":core-vault")
project(":core-vault").projectDir = file("core-vault")
include(":app-passwords")
project(":app-passwords").projectDir = file("apps/passwords")
include(":app-authenticator")
project(":app-authenticator").projectDir = file("apps/authenticator")
include(":app-email")
project(":app-email").projectDir = file("apps/email")
include(":app-maps")
project(":app-maps").projectDir = file("apps/maps")
include(":app-translate")
project(":app-translate").projectDir = file("apps/translate")
include(":app-feedback")
project(":app-feedback").projectDir = file("apps/feedback")
