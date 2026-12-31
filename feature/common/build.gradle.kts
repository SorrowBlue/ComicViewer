plugins {
    alias(libs.plugins.comicviewer.multiplatformFeature)
    alias(libs.plugins.comicviewer.multiplatformCompose)
}

kotlin {
    android {
        namespace = "com.sorrowblue.comicviewer.feature.common"
    }
    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.coil3.compose)
                implementation(libs.androidx.pagingCompose)
            }
        }
    }
}

compose {
    resources {
        publicResClass = true
    }
}
