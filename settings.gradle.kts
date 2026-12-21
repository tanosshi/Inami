pluginManagement {
    includeBuild("build-logic")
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
        // JitPack: required for NewPipeExtractor (com.github.TeamNewPipe) and the
        // youtubedl-android JitPack alternate (com.github.yausername). See gradle/libs.versions.toml.
        maven("https://jitpack.io")
    }
}

rootProject.name = "Inami"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include(":app")


include(":core:model")
include(":core:common")
include(":core:designsystem")
include(":core:database")
include(":core:data")
include(":core:playback")
include(":core:external-audio")
include(":core:metadata")
include(":core:network")
include(":core:remote")
include(":core:ambience")
include(":core:provider-api")
include(":core:diagnostics")
include(":provider:soulseek")
include(":provider:soundcloud")
include(":provider:spotify")
include(":provider:newpipe")
include(":provider:youtube")
include(":provider:scrapers")

include(":feature:shell")
include(":feature:player")
include(":feature:library")
include(":feature:lyrics")
include(":feature:streaming")
include(":feature:profile")
include(":feature:widget")
include(":feature:recap")
include(":baselineprofile")
