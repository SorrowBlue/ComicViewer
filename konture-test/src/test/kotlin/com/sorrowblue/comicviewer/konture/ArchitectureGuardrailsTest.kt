/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.konture

import io.github.baole.konture.Konture
import io.github.baole.konture.SourceSets
import io.github.baole.konture.assertNoCycles
import io.github.baole.konture.classes
import io.github.baole.konture.modules
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Architecture guardrail tests verifying module dependencies and class structure conventions.
 */
class ArchitectureGuardrailsTest {

    /**
     * Ensures there are no cyclic dependencies between modules.
     */
    @Test
    fun `no cycles between modules`() {
        Konture.assertNoCycles()
    }

    /**
     * Ensures `:core:logger` does not depend on any other project modules.
     */
    @Test
    fun `core logger is standalone`() {
        Konture.modules()
            .that().haveNamePath(":core:logger")
            .should().beStandalone()
            .check()
    }

    /**
     * Ensures `:domain:model` does not depend on any other project modules (except `:core:logger`).
     */
    @Test
    fun `domain model only depends on core logger`() {
        Konture.modules()
            .that().haveNamePath(":domain:model")
            .should().onlyDependOn(":core:logger")
            .check()
    }

    /**
     * Ensures `:domain:repository` only depends on `:domain:model` (plus `:core:logger`).
     */
    @Test
    fun `domain repository only depends on domain model`() {
        Konture.modules()
            .that().haveNamePath(":domain:repository")
            .should().onlyDependOn(
                ":domain:model",
                ":core:logger",
            )
            .check()
    }

    /**
     * Ensures `:domain:service` only depends on `:domain:model` (plus `:core:logger`).
     */
    @Test
    fun `domain service only depends on domain model`() {
        Konture.modules()
            .that().haveNamePath(":domain:service")
            .should().onlyDependOn(
                ":domain:model",
                ":core:logger",
            )
            .check()
    }

    /**
     * Ensures `:domain:usecase` only depends on `:domain:model`, `:domain:repository`, and `:domain:service` (plus `:core:logger`).
     */
    @Test
    fun `domain usecase only depends on domain layer`() {
        Konture.modules()
            .that().haveNamePath(":domain:usecase")
            .should().onlyDependOn(
                ":domain:model",
                ":domain:repository",
                ":domain:service",
                ":core:logger",
            )
            .check()
    }

    /**
     * Ensures the `data` layer does not depend on `feature`, `app`, `:domain:usecase`, or UI `framework` modules.
     */
    @Test
    fun `data layer does not depend on feature, app, usecase, or ui framework layers`() {
        Konture.modules()
            .that().haveNameMatching(":data:**")
            .should().mustNotDependOn(
                ":feature:**",
                ":app:**",
                ":domain:usecase",
                ":framework:ui**",
                ":framework:designsystem",
            )
            .check()
    }

    /**
     * Ensures the `framework` layer does not depend on `feature`, `data`, `app`, or domain business layers.
     */
    @Test
    fun `framework layer does not depend on feature, data, app, or domain business layers`() {
        Konture.modules()
            .that().haveNameMatching(":framework:**")
            .should().mustNotDependOn(
                ":feature:**",
                ":data:**",
                ":app:**",
                ":domain:usecase",
                ":domain:repository",
                ":domain:service",
            )
            .check()
    }

    /**
     * Ensures the `feature` layer does not depend on `data`, `app`, `:domain:repository`, or `:domain:service`.
     */
    @Test
    fun `feature layer does not depend on data, app, or domain internals`() {
        Konture.modules()
            .that().haveNameMatching(":feature:**")
            .should().mustNotDependOn(
                ":data:**",
                ":app:**",
                ":domain:repository",
                ":domain:service",
            )
            .check()
    }

    /**
     * Ensures `:feature:**:nav` modules only depend on lightweight navigation contracts.
     */
    @Test
    fun `feature nav modules only depend on lightweight navigation contracts`() {
        Konture.modules()
            .that().haveNameMatching(":feature:**:nav")
            .should().onlyDependOn(
                ":domain:model",
                ":core:logger",
                ":framework:navigation",
                ":framework:navigation:processor",
            )
            .check()
    }

    /**
     * Ensures `feature` modules do not directly depend on other `feature` modules,
     * except submodules within the same feature group, `:feature:common`, or `:nav` navigation
     * modules.
     */
    @Test
    fun `feature modules do not directly depend on other feature modules`() {
        val featureGroups = Konture.projectGraph.getAllModules()
            .map { it.path }
            .filter { it.startsWith(":feature:") }
            .map { it.removePrefix(":feature:").substringBefore(":") }
            .distinct()
            .sorted()

        assertTrue(featureGroups.isNotEmpty(), "Expected at least one :feature:* module in projectGraph")

        featureGroups.forEach { feature ->
            Konture.modules()
                .that().haveNamePath { it == ":feature:$feature" || it.startsWith(":feature:$feature:") }
                .should().mustNotDependOn("other feature non-nav module") { target ->
                    target.startsWith(":feature:") &&
                        target != ":feature:$feature" &&
                        !target.startsWith(":feature:$feature:") &&
                        target != ":feature:common" &&
                        !target.endsWith(":nav")
                }
                .check()
        }
    }

    /**
     * Ensures production `framework` modules (excluding `:framework:ui:preview`) do not depend on `:domain:model`.
     */
    @Test
    fun `framework production modules do not depend on domain model`() {
        Konture.modules()
            .that().haveNamePath { it.startsWith(":framework:") && it != ":framework:ui:preview" }
            .should().mustNotDependOn(":domain:model")
            .check()
    }

    /**
     * Ensures `:app:share` production configurations do not depend on `feature` implementation
     * modules (only `:nav` contracts).
     */
    @Test
    fun `app share does not depend on feature implementation modules`() {
        val shareModule = requireNotNull(
            Konture.projectGraph.getAllModules().firstOrNull { it.path == ":app:share" },
        ) {
            "Expected :app:share module in projectGraph"
        }

        val illegalDeps = shareModule.dependencies
            .filterNot { it.configuration.contains("Test", ignoreCase = true) }
            .filter { dep ->
                dep.targetPath.startsWith(":feature:") && !dep.targetPath.endsWith(":nav")
            }
            .map { "${it.configuration} -> ${it.targetPath}" }
            .distinct()
            .sorted()

        assertTrue(
            illegalDeps.isEmpty(),
            "Expected :app:share production configurations not to depend on feature implementation modules, but found: $illegalDeps",
        )
    }

    /**
     * Ensures all `RepositoryImpl`, `:domain:service` concrete types, and `UseCaseImpl` classes are `internal`.
     */
    @Test
    fun `repository, service, and usecase implementations are internal`() {
        Konture.classes(SourceSets.production())
            .that().nameEndsWith("RepositoryImpl")
            .should().beInternal()
            .check()

        Konture.classes(SourceSets.production())
            .that().inModule(":domain:service")
            .and().areTopLevel()
            .and().not().areInterfaces()
            .should().beInternal()
            .check()

        Konture.classes(SourceSets.production())
            .that().nameEndsWith("UseCaseImpl")
            .should().beInternal()
            .check()
    }

    /**
     * Ensures domain `Repository` and public `Service` declarations are interfaces.
     */
    @Test
    fun `domain repository and service contracts are interfaces`() {
        Konture.classes(SourceSets.production())
            .that().inModule(":domain:repository")
            .and().nameEndsWith("Repository")
            .should().beInterfaces()
            .check()

        Konture.classes(SourceSets.production())
            .that().inModule(":domain:service")
            .and().nameEndsWith("Service")
            .and().bePublic()
            .should().beInterfaces()
            .check()
    }

    /**
     * Ensures `UseCase` contracts in `:domain:usecase` are abstract classes or interfaces.
     */
    @Test
    fun `usecase contracts are abstract classes or interfaces`() {
        Konture.classes(SourceSets.production())
            .that().inModule(":domain:usecase")
            .and().nameEndsWith("UseCase")
            .should().beAbstract()
            .orShould().beInterfaces()
            .check()
    }

    /**
     * Ensures `ViewModel` classes are `internal` and do not reside in `domain` or `data` layers.
     */
    @Test
    fun `viewmodels are internal and do not reside in domain or data layers`() {
        Konture.classes(SourceSets.production())
            .that().nameEndsWith("ViewModel")
            .should().notInPackage("..domain..", "..data..")
            .andShould().notInModules(":domain:**", ":data:**")
            .andShould().beInternal()
            .check()
    }

    /**
     * Ensures database DAOs and entities in `:data:database` are `internal`.
     */
    @Test
    fun `database DAOs and entities are internal`() {
        Konture.classes(SourceSets.production())
            .that().inModule(":data:database")
            .and().nameEndsWith("Dao", "Entity")
            .should().beInternal()
            .check()
    }
}
