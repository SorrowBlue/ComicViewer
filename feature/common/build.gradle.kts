plugins {
    alias(libs.plugins.comicviewer.multiplatformLibrary)
    alias(libs.plugins.comicviewer.multiplatformCompose)
}

kotlin {
    android {
        namespace = "com.sorrowblue.comicviewer.feature.common"
        androidResources.enable = true
    }
    compilerOptions {
        freeCompilerArgs.addAll(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi",
            "-opt-in=androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi",
        )
    }
    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.domain.model)
                implementation(projects.framework.designsystem)
                implementation(projects.framework.ui)
                implementation(projects.framework.ui.preview)

                implementation(libs.androidx.navigation3UI)
                implementation(libs.androidx.pagingCommon)
                implementation(libs.androidx.pagingCompose)
                implementation(libs.androidx.windowCore)
                implementation(libs.coil3.compose)
                implementation(libs.compose.componentsResources)
                implementation(libs.compose.material3)
                implementation(libs.compose.material3Adaptive)
                implementation(libs.compose.preview)
                implementation(libs.kotlinx.coroutinesCore)
                implementation(libs.kotlinx.serializationCore)
            }
        }
    }
}

compose {
    resources {
        publicResClass = true
    }
}
