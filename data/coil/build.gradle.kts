plugins {
    alias(libs.plugins.comicviewer.multiplatformLibrary)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    android {
        namespace = "com.sorrowblue.comicviewer.data.coil"
    }
    sourceSets {
        commonMain {
            dependencies {
                implementation(projects.domain.repository)
                implementation(projects.framework.startup)
                api(libs.coil3.core)
                implementation(libs.coil3)
                implementation(libs.kotlinx.io)
                implementation(libs.kotlinx.ioOkio)
                implementation(libs.kotlinx.serializationJson)
            }
        }
        androidMain {
            dependencies {
                implementation(projects.framework.common)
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
