plugins {
    alias(libs.plugins.comicviewer.multiplatformFeature)
}

kotlin {
    android {
        namespace = "com.sorrowblue.comicviewer.feature.book"
    }
    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.feature.book.nav)
                implementation(projects.feature.common)
                implementation(projects.feature.permission.nav)
                implementation(projects.feature.settings.nav)
                implementation(libs.coil3.compose)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlinx.coroutinesTest)
            }
        }
    }

    compilerOptions {
        freeCompilerArgs.add("-XXLanguage:+UnnamedLocalVariables")
    }
}
