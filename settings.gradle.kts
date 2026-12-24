pluginManagement {
    includeBuild("build-logic")
}

rootProject.name = "bos-neptune-patches"

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        mavenCentral()
        google {
            content { includeGroup("com.android.tools") }
        }
        // Morphe CLI is only published as a GitHub release jar.
        ivy("https://github.com/MorpheApp/morphe-desktop/releases/download/") {
            name = "MorpheReleases"
            patternLayout { artifact("v[revision]/[module]-[revision]-all.jar") }
            metadataSources { artifact() }
            content { includeModule("app.morphe", "morphe-desktop") }
        }
    }
}

include(":patches")
