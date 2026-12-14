pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google(); mavenCentral()
        // GeckoView, the Firefox engine behind Web Explorer.
        maven("https://maven.mozilla.org/maven2/")
    }
}
rootProject.name = "Retrodesk"
include(":app")
include(":keyboard")
include(":sdk")
include(":plugin-rchat")
