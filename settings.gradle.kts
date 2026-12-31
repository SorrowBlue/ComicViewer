enableFeaturePreview("STABLE_CONFIGURATION_CACHE")
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("build-logic")
    repositories {
        exclusiveContent {
            forRepository {
                google()
            }
            filter {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google\\.android.*")
                includeGroupByRegex("com\\.google\\.testing.*")
            }
        }
        google {
            content {
                includeGroupByRegex("com\\.google.*")
            }
        }
        maven {
            name = "Google Maven Central Mirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            mavenContent {
                releasesOnly()
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("org.jetbrains.kotlinx.kover.aggregation") version "0.9.11"
    id("com.android.settings") version "9.5.3"
    id("io.github.baole.konture") version "1.0.4"
    id("dev.iurysouza.modulegraph.settings") version "0.16.0"
}

android {
    targetSdk = 37
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }
    minSdk = 31
}

kover {
    // -Pkover

    reports {
        // -Pkover.classes.excludes=classes.to.include.*
        excludedClasses.add("androidx.*")
        excludedClasses.add("*generated*")
        excludedClasses.add("*logcat*")

        verify {
            // -Pkover.verify.warn=true
            warningInsteadOfFailure = true
        }
    }
}

@Suppress("UnstableApiUsage")
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        exclusiveContent {
            forRepository {
                google()
            }
            filter {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("androidx.*")
                includeGroupByRegex("com\\.google\\.android.*")
                includeGroupByRegex("com\\.google\\.testing.*")
            }
        }
        google {
            content {
                includeGroupByRegex("com\\.google.*")
            }
        }
        maven {
            name = "Google Maven Central Mirror"
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            mavenContent {
                releasesOnly()
            }
        }
        mavenCentral()
        maven {
            name = "Central Portal Snapshots"
            url = uri("https://central.sonatype.com/repository/maven-snapshots/")

            mavenContent {
                snapshotsOnly()
            }
            content {
                includeGroupByRegex("com\\.sorrowblue.*")
            }
        }
        mavenLocal {
            content {
                includeGroupByRegex("com\\.sorrowblue.*")
            }
        }
    }
}

rootProject.name = "comicviewer"

include(":core:logger")

include(":app:androidApp")
include(":app:androidBenchmark")
include(":app:ios")
include(":app:jvmApp")
include(":app:share")
include(":app:sync")

include(":framework:common")
include(":framework:background")
include(":framework:designsystem")
include(":framework:navigation")
include(":framework:navigation:processor")
include(":framework:notification")
include(":framework:permission")
include(":framework:startup")
include(":framework:test")
include(":framework:ui")
include(":framework:ui:preview")

include(":domain:model")
include(":domain:repository")
include(":domain:service")
include(":domain:usecase")

include(":data:coil")
include(":data:database")
include(":data:datastore")
include(":data:reader:zip")
include(":data:reader:document")
include(":data:storage")
include(":data:storage:smb")
include(":data:storage:device")


include(":feature:authentication")
include(":feature:authentication:nav")
include(":feature:book")
include(":feature:book:nav")
include(":feature:bookshelf")
include(":feature:bookshelf:edit")
include(":feature:bookshelf:info")
include(":feature:bookshelf:nav")
include(":feature:collection")
include(":feature:collection:add")
include(":feature:collection:editor")
include(":feature:collection:nav")
include(":feature:common")
include(":feature:file")
include(":feature:file:nav")
include(":feature:folder")
include(":feature:folder:nav")
include(":feature:history")
include(":feature:permission")
include(":feature:permission:nav")
include(":feature:readlater")
include(":feature:search")
include(":feature:search:nav")
include(":feature:settings")
include(":feature:settings:common")
include(":feature:settings:extension")
include(":feature:settings:display")
include(":feature:settings:folder")
include(":feature:settings:info")
include(":feature:settings:nav")
include(":feature:settings:security")
include(":feature:settings:viewer")
include(":feature:tutorial")
include(":feature:tutorial:nav")
include(":konture-test")

