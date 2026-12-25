pluginManagement {
    repositories {
        google {
            content {
                excludeGroupByRegex("org\\.jetbrains(\\..*)?")
                excludeGroup("com.google.devtools.ksp")
            }
        }
        maven(providers.gradleProperty("paperreader.mavenCentralMirror").get()) {
            name = "MavenCentralMirror"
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
        maven(providers.gradleProperty("paperreader.mavenCentralMirror").get()) {
            name = "MavenCentralMirror"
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
