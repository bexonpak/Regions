pluginManagement {
    buildscript {
        repositories {
            google()
            mavenCentral()
        }
        dependencies {
            // The embedded AGP 7.0.3 D8 crashes on the LibADB and SPAKE2 class files.
            // Keep the existing Gradle/AGP/JDK versions and pin the verified dexer.
            classpath("com.android.tools:r8:8.3.37")
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://jitpack.io")
            metadataSources { mavenPom(); ignoreGradleMetadataRedirection() }
            content { includeGroupByRegex("com\\.github\\.MuntashirAkon(\\..*)?") }
        }
    }
}
rootProject.name = "regions"
include(":app")
include(":lib")
