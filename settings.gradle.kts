pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "AndroidSpielebox"
include(":app", ":core", ":sudoku", ":nonogram", ":binairo", ":solitaire", ":puzzle", ":viergewinnt", ":schiffe")
