plugins {
    alias(libs.plugins.comicviewer.multiplatformFeature)
}

kotlin {
    android {
        namespace = "com.sorrowblue.comicviewer.feature.search"
    }
    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.feature.book.nav)
                implementation(projects.feature.collection.nav)
                implementation(projects.feature.common)
                implementation(projects.feature.file.nav)
                implementation(projects.feature.folder.nav)
                implementation(projects.feature.search.nav)
                implementation(projects.feature.settings.nav)
                implementation(libs.androidx.pagingCommon)
                implementation(libs.androidx.pagingCompose)
                implementation(libs.kotlinx.collectionsImmutable)
            }
        }
    }
}
