pluginManagement {
    repositories {
        google()
        maven("https://repo1.maven.org/maven2/")   // Maven Central's other address (the main one can rate-limit)
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://repo1.maven.org/maven2/")
        mavenCentral()
    }
}
rootProject.name = "DragWheel"
include(":app")
