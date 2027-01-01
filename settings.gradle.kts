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

rootProject.name = "CahangirLauncher"
include(":app")
// The assistant ("Cahangir Asistan"): its own small app, opened by calling 22426447. It does not use or open the launcher.
include(":assistant")
// A pretend speech recognizer for the assistant's emulator walk.
include(":assistant-ear")
