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
        maven("https://maven.mozilla.org/maven2") { content { includeGroup("org.mozilla.geckoview") } }
        mavenLocal {
            content {
                includeGroup("io.github.kerneldroid")
            }
        }
    }
}
rootProject.name = "ReelMaster"
include(":app", ":reel", ":terminal-emulator", ":terminal-view")

val karchiverTextDir = providers.gradleProperty("karchiver.tools.dir").orNull
    ?.let(::file)
    ?: listOf(
        file("karchiver-tools/karchiver-text"),
        file("../karchiver-tools/karchiver-text")
    ).firstOrNull { it.isDirectory }
    ?: file("karchiver-tools/karchiver-text")
require(karchiverTextDir.isDirectory) {
    "Missing :karchiver-text module directory at ${karchiverTextDir.absolutePath}. Run 'git submodule update --init --recursive'."
}
include(":karchiver-text")
project(":karchiver-text").projectDir = karchiverTextDir
