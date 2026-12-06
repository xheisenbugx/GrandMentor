pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // The JVM half of rustls-platform-verifier (HTTPS certificate checks for the Rust mentor
        // client), published by the rustls project as a Maven repo on GitHub. Only org.rustls
        // artifacts are looked up there.
        exclusiveContent {
            forRepository {
                maven("https://raw.githubusercontent.com/rustls/rustls-platform-verifier/maven-archive/android-release-support/maven/")
            }
            filter { includeGroup("org.rustls") }
        }
    }
}

rootProject.name = "GrandMentor"
include(":app")
include(":baselineprofile")
