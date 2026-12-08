/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer

import org.gradle.api.Project
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.jvm.toolchain.JvmVendorSpec
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinBaseExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.ReturnValueCheckerMode

/** Configure base Kotlin options */
inline fun <reified T : KotlinBaseExtension> Project.configureKotlin() = configure<T> {
    jvmToolchain {
        vendor.set(JvmVendorSpec.ADOPTIUM)
        languageVersion.set(libs.versions.java.map(JavaLanguageVersion::of))
    }
    require(this is KotlinAndroidProjectExtension || this is KotlinMultiplatformExtension) {
        "Unsupported project extension $this ${T::class}"
    }
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    returnValueCheckerMode.set(ReturnValueCheckerMode.Full)
    compilerOptions {
        optIn.add("kotlin.ExperimentalStdlibApi")
        freeCompilerArgs.add("-Xexpect-actual-classes")
        freeCompilerArgs.add("-Xexplicit-context-arguments")
        freeCompilerArgs.add("-Xcollection-literals")
        freeCompilerArgs.add("-Xconsistent-data-class-copy-visibility")
        freeCompilerArgs.add("-Xcompanion-blocks-and-extensions")
        freeCompilerArgs.add("-Xcontext-sensitive-resolution")

        allWarningsAsErrors.set(
            providers.gradleProperty("warningsAsErrors")
                .map(String::toBoolean)
                .orElse(false),
        )
    }
}
