import com.sorrowblue.comicviewer.GitTagValueSource

plugins {
    alias(libs.plugins.comicviewer.multiplatformFeature)
    alias(libs.plugins.buildconfig)
}

kotlin {
    android {
        namespace = "com.sorrowblue.comicviewer.feature.settings.info"
    }
    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.feature.settings.common)
                implementation(projects.feature.settings.nav)
                implementation(projects.feature.tutorial.nav)
                implementation(libs.kotlinx.datetime)
                implementation(libs.aboutlibraries.compose)
            }
        }
    }
}

val useDynamicVersion = providers.environmentVariable("CI")
    .map(String::toBoolean)
    .orElse(false)
    .zip(
        providers.gradleProperty("useGitVersion")
            .map(String::toBoolean)
            .orElse(false),
    ) { isCi, useGitVersion -> isCi || useGitVersion }

val versionNameProvider: Provider<String> = useDynamicVersion.flatMap { enabled ->
    if (enabled) {
        providers.of(GitTagValueSource::class) {}
    } else {
        providers.provider { "0.0.0-dev" }
    }
}

val buildTimestampProvider: Provider<Long> = useDynamicVersion.flatMap { enabled ->
    if (enabled) {
        providers.exec {
            commandLine("git", "log", "-1", "--format=%ct")
            isIgnoreExitValue = true
        }.standardOutput.asText.map { output ->
            output.trim().toLongOrNull()?.times(1000L) ?: 0L
        }
    } else {
        providers.provider { 0L }
    }
}

buildConfig {
    packageName = "com.sorrowblue.comicviewer.feature.settings"
    buildConfigField("VERSION_NAME", versionNameProvider)
    buildConfigField("TIMESTAMP", buildTimestampProvider)
}
