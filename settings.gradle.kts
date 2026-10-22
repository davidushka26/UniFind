pluginManagement { repositories { gradlePluginPortal(); mavenCentral() } }
dependencyResolutionManagement { repositories { mavenCentral() } }
rootProject.name = "campus-lost-found"
include("server:common", "server:identity", "server:lostfound", "server:storage", "server:app")
