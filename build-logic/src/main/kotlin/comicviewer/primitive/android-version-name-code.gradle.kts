/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package comicviewer.primitive

import com.sorrowblue.comicviewer.AndroidVersionCodeValueSource
import com.sorrowblue.comicviewer.GitPlaneTagValueSource

plugins {
    com.android.application
}

val gitVersionCodeProvider =
    providers.of(AndroidVersionCodeValueSource::class) {}.map(String::toInt)
val gitVersionNameProvider = providers.of(GitPlaneTagValueSource::class) {}

androidComponents {
    onVariants(selector().all()) { variant ->
        variant.outputs.forEach { output ->
            if (variant.buildType == "debug") {
                output.versionName.set("0.0.0-debug")
                output.versionCode.set(1)
            } else {
                output.versionName.set(gitVersionNameProvider)
                output.versionCode.set(gitVersionCodeProvider)
            }
        }
    }
}
