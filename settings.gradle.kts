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

plugins { id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0" }

dependencyResolutionManagement {
  repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
  repositories {
    google()
    mavenCentral()
    maven { url = uri("https://jitpack.io") }
  }
}

rootProject.name = "A2Z DroidHub"

include(":app")
include(":audio-adapter-api")
include(":audio-adapter-generic")
include(":audio-adapter-sony")
include(":audio-adapter-nothing")
include(":audio-adapter-samsung")
include(":audio-adapter-apple")
include(":audio-adapter-oneplus")
include(":audio-adapter-oppo")
include(":audio-adapter-realme")

