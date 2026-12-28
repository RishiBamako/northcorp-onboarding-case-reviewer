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

rootProject.name = "OnboardingCaseReviewer"

include(
    ":app",
    ":core:model",
    ":core:domain",
    ":core:database",
    ":core:network",
    ":core:datastore",
    ":core:designsystem",
    ":feature:cases",
    ":feature:review",
    ":feature:history",
    ":feature:settings",
)
