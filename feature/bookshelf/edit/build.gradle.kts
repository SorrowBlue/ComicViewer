plugins {
    alias(libs.plugins.comicviewer.multiplatformFeature)
}

tasks.withType<Test>().configureEach {
    if (name.contains("AndroidHostTest")) {
        filter {
            isFailOnNoMatchingTests = false
            excludeTestsMatching("*UiTest")
        }
    }
}

kotlin {
    android {
        namespace = "com.sorrowblue.comicviewer.feature.bookshelf.edit"
    }
    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.feature.bookshelf.nav)
                implementation(projects.feature.permission.nav)
                implementation(projects.framework.permission)
                implementation(libs.androidx.navigationeventCompose)
                implementation(libs.filekit.compose)
                implementation(libs.kotlinx.collectionsImmutable)
            }
        }
        androidMain {
            dependencies {
                implementation(libs.androidx.coreKtx)
            }
        }
        commonTest {
            dependencies {
                implementation(projects.framework.test)
                implementation(libs.compose.uiTest)
            }
        }
        jvmTest {
            dependencies {
                implementation(libs.kotlinx.coroutinesSwing)
            }
        }
    }
}
