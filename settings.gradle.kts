pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral(); maven { url = uri("https://jitpack.io"); content { includeGroup("org.fossify"); includeGroup("com.klinkerapps") } } } }
rootProject.name = "ATOMIC SMS"
include(":app")
