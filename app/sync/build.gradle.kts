plugins {
    alias(libs.plugins.comicviewer.multiplatformLibrary)
}

kotlin {
    android {
        namespace = "com.sorrowblue.comicviewer.app.sync"
    }
    sourceSets {
        commonMain {
            dependencies {
                api(projects.domain.repository)
                implementation(projects.domain.usecase)
            }
        }
        androidMain {
            dependencies {
                implementation(projects.framework.background)
                implementation(projects.framework.common)
                implementation(projects.framework.notification)
                implementation(projects.framework.startup)
                implementation(libs.androidx.coreKtx)
                implementation(libs.filekit.core)
            }
        }
        noAndroid {
            dependencies {
                implementation(projects.framework.startup)
            }
        }
        jvmMain {
            dependencies {
                implementation(projects.framework.notification)
            }
        }
        noAndroidTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutinesTest)
            }
        }
    }
}
