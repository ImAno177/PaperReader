pluginManagement {
    repositories {
        google {
            content {
                excludeGroupByRegex("org\\.jetbrains(\\..*)?")
                excludeGroup("com.google.devtools.ksp")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google {
            content {
                excludeGroupByRegex("org\\.jetbrains(\\..*)?")
                excludeGroup("com.google.devtools.ksp")
            }
        }
        mavenCentral()
    }
}

rootProject.name = "PaperReader"
include(
    ":app",
    ":logic",
    ":extension-api",
    ":baselineprofile",
)
