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
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "MonitoringDevices"
include(":app")

include(":core:common-ui")
include(":core:document:api")
include(":core:document:impl")
include(":core:file-access")
include(":core:logger:client:api")

include(":features:file-manager")
include(":features:document-viewer")
include(":features:nearby-scanner")
include(":features:condition-data-fetcher")
include(":core:flipper")
include(":core:flipper-proto")
