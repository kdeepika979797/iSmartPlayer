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

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "iSmartPlayer"

include(":app")
include(":core:common")
include(":core:designsystem")
include(":core:database")
include(":core:datastore")
include(":core:security")
include(":core:permissions")
include(":core:asr")
include(":domain")
include(":data")
include(":playback")
include(":feature:home")
include(":feature:videos")
include(":feature:folders")
include(":feature:music")
include(":feature:player")
include(":feature:library")
include(":feature:network")
include(":feature:privatefolder")
include(":feature:settings")
