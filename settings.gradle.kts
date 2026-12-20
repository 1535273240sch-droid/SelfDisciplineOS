pluginManagement {
    repositories {
        google { content { includeGroupByRegex("com\\.android.*|androidx\\..*|com\\.google\\.testing.*") } }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android(\\..*)?|androidx\\..*|com\\.google\\.(android|testing|firebase)(\\..*)?")
            }
        }
        mavenCentral()
        maven("https://jitpack.io") { content { includeGroup("com.github.topjohnwu.libsu") } }
    }
}
rootProject.name = "MistPulse"
include(":app")
