# ComicViewer

[![Lint, Test, and Build](https://github.com/SorrowBlue/ComicViewer/actions/workflows/lint-test-build.yml/badge.svg)](https://github.com/SorrowBlue/ComicViewer/actions/workflows/lint-test-build.yml)
[![Release](https://github.com/SorrowBlue/ComicViewer/actions/workflows/release.yml/badge.svg)](https://github.com/SorrowBlue/ComicViewer/actions/workflows/release.yml)
[![Deploy Dokka](https://github.com/SorrowBlue/ComicViewer/actions/workflows/gh-pages.yml/badge.svg)](https://github.com/SorrowBlue/ComicViewer/actions/workflows/gh-pages.yml)

## Developer Guide

**For comprehensive development guidelines, please refer to [AGENTS.md](AGENTS.md)**

AGENTS.md contains detailed information about:

- Project setup and environment configuration
- Build and test commands
- Code style guidelines and best practices
- Architecture and module structure
- Pull Request policies and release process

## Release Automation

ComicViewer uses automated GitHub Actions workflows for releases.
See [docs/release-automation.md](docs/release-automation.md) for details on the automated release
process that builds and deploys both Android and JVM versions.

## Coding rules

Follow Android's [Kotlin style guide](https://developer.android.com/kotlin/style-guide).
Also, use [trailing comma](https://kotlinlang.org/docs/coding-conventions.html#trailing-commas).

Use [detekt](https://github.com/detekt/detekt) as a static code analysis tool.

## Plugin configuration

<link
  href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.5.1/css/all.min.css"
  rel="stylesheet"
/>

```mermaid
---
title: Plugin configuration
---
graph LR
    comicviewer.primitive.detekt
    comicviewer.primitive.dokka
    comicviewer.primitive.lint
    comicviewer.primitive.metro
    comicviewer.primitive.aboutlibraries
    comicviewer.primitive.android-version-name-code
    comicviewer.primitive.jvm-app-version

    comicviewer.convention.android-application --> comicviewer.primitive.lint
    comicviewer.convention.android-application --> comicviewer.primitive.detekt
    comicviewer.convention.android-application --> comicviewer.primitive.dokka
    comicviewer.convention.android-application --> comicviewer.primitive.aboutlibraries

    comicviewer.convention.multiplatform-library --> comicviewer.primitive.lint
    comicviewer.convention.multiplatform-library --> comicviewer.primitive.detekt
    comicviewer.convention.multiplatform-library --> comicviewer.primitive.dokka
    comicviewer.convention.multiplatform-library -. non-excluded modules .-> comicviewer.primitive.metro

    comicviewer.convention.multiplatform-compose
    comicviewer.convention.navigation-library

    comicviewer.convention.multiplatform-feature --> comicviewer.convention.multiplatform-library
    comicviewer.convention.multiplatform-feature --> comicviewer.convention.multiplatform-compose
    comicviewer.convention.multiplatform-feature --> comicviewer.convention.navigation-library
```

## Module configuration

| Module  |                |              | Overview               |
|---------|----------------|--------------|------------------------|
| app     | androidApp     |              | Android Application |
| app     | androidBenchmark|             | Android Benchmark Module |
| app     | jvmApp         |              | JVM (Desktop) Application |
| app     | ios            |              | iOS Application |
| app     | share          |              | Platform shared entry point |
| app     | sync           |              | Background data synchronization and scan implementations |
| core    | logger         |              | Shared logging utilities |
| domain  | model          |              | Domain models and entities (Core) |
| domain  | repository     |              | Repository interfaces and ports (Data access abstractions) |
| domain  | service        |              | Domain services and pure business logic |
| domain  | usecase        |              | Concrete use cases and application workflow orchestration |
| data    | coil           |              | Thumbnail and image loading implementations |
| data    | database       |              | Room database implementations |
| data    | datastore      |              | Datastore for settings and status persistence |
| data    | reader         | document     | PDF/Document file reader implementations |
| data    | reader         | zip          | ZIP/Archive file reader implementations |
| data    | storage        |              | File storage client abstractions |
| data    | storage        | device       | Local device storage implementations |
| data    | storage        | smb          | SMB network storage implementations |
| feature | authentication |              | Login/Authentication screen |
| feature | authentication | nav          | Authentication navigation |
| feature | book           |              | Comic viewer screen |
| feature | book           | nav          | Comic viewer navigation |
| feature | bookshelf      |              | Bookshelf/Library screen |
| feature | bookshelf      | edit         | Bookshelf editing screen |
| feature | bookshelf      | info         | Bookshelf information screen |
| feature | bookshelf      | nav          | Bookshelf navigation |
| feature | collection      |              | Collection screen |
| feature | collection      | add          | Add collection screen |
| feature | collection      | editor       | Edit collection screen |
| feature | collection      | nav          | Collection navigation |
| feature | common          |              | Shared domain UI components |
| feature | file           |              | File information screen |
| feature | file           | nav          | File information navigation |
| feature | folder         |              | Folder navigation screen |
| feature | folder         | nav          | Folder navigation |
| feature | history        |              | Reading history screen |
| feature | permission     |              | Permission request screen |
| feature | permission     | nav          | Permission navigation |
| feature | readlater      |              | Read later screen |
| feature | search         |              | Search and discovery screen |
| feature | search         | nav          | Search navigation |
| feature | settings       |              | Settings top screen |
| feature | settings       | common       | Common settings definitions |
| feature | settings       | extension    | Extension settings screen |
| feature | settings       | display      | Display/UI settings screen |
| feature | settings       | folder       | Folder settings screen |
| feature | settings       | info         | Application information screen |
| feature | settings       | nav          | Settings navigation |
| feature | settings       | security     | Security settings screen |
| feature | settings       | viewer       | Viewer settings screen |
| feature | tutorial       |              | User onboarding screen |
| feature | tutorial       | nav          | Tutorial navigation |
| framework| common        |              | Common utilities |
| framework| background    |              | Background task processing implementations |
| framework| designsystem  |              | Design system components |
| framework| navigation    |              | Navigation contracts and shared helpers |
| framework| navigation    | processor    | KSP navigation key processor |
| framework| notification  |              | Notification processing implementations |
| framework| permission    |              | Permission management implementations |
| framework| startup       |              | Application startup initialization |
| framework| test          |              | Testing utilities |
| framework| ui            |              | Shared UI components |
| framework| ui            | preview      | Shared Compose preview helpers |
| konture-test |           |              | Architecture guardrail tests (Konture) |

## Architecture Overview (Onion Architecture Mapping)

ComicViewer adheres to the principles of **Onion Architecture**, placing the Domain Model at its core with all dependencies pointing inward:

- **Layer 1: Domain Model (Core)**: Pure Kotlin entities, value objects, and domain errors (`:domain:model`).
- **Layer 2: Domain Services & Repository Ports**: Pure domain logic services (`:domain:service`) and Gateway/Port interfaces (`:domain:repository`) abstracting data access, storage, and background tasks.
- **Layer 3: Application Services / Use Cases**: Concrete use cases orchestrating domain logic, domain services, and repository abstractions (`:domain:usecase`).
- **Layer 4: Outer Ring (Infrastructure, Presentation & Composition Root)**:
  - **Presentation (UI)**: UI screens and viewmodels (`:feature:*`), shared design system (`:framework:designsystem`), and UI components (`:framework:ui`).
  - **Infrastructure**: Database (`:data:database`), storage/network (`:data:storage:*`), image loading (`:data:coil`), and platform services (`:framework:background`, `:framework:notification`, `:framework:permission`, `:framework:startup`).
  - **Composition Root & Platform Shell**: Each platform app (`:app:androidApp`, `:app:jvmApp`, `:app:ios`) wires the Metro DI graph (`AppScope`) via `diSubprojects`. `:app:share` provides the shared UI entry point, and `:app:sync` handles background synchronization.

## Module dependencies

```mermaid
graph TD
    subgraph core [core - Base Utilities]
        :core:logger
    end

    subgraph app [app - Composition Root & Platform Shell]
        :app:androidApp --> :app:share
        :app:jvmApp --> :app:share
        :app:ios --> :app:share
        :app:androidBenchmark --> :app:androidApp
        :app:share --> :domain:model
        :app:share --> :domain:usecase
        :app:share --> :framework:common
        :app:share --> :framework:designsystem
        :app:share --> :framework:navigation
        :app:share --> :framework:ui
        :app:sync --> :domain:repository
        :app:sync --> :domain:usecase
        :app:sync --> :framework:background
        :app:sync --> :framework:notification
    end

    subgraph feature [feature - Presentation]
        :feature:common --> :domain:model
        :feature:common --> :framework:designsystem
        :feature:common --> :framework:ui
        :feature:common --> :framework:ui:preview
        :feature:book --> :feature:common
        :feature:bookshelf --> :feature:common
        :feature:bookshelf --> :feature:bookshelf:nav
        :feature:bookshelf:edit --> :feature:bookshelf:nav
        :feature:bookshelf:edit --> :framework:permission
        :feature:bookshelf:info --> :feature:bookshelf:nav
        :feature:bookshelf:info --> :feature:common
        :feature:bookshelf:info --> :framework:permission
        :feature:collection --> :feature:collection:nav
        :feature:collection --> :feature:common
        :feature:collection:add --> :feature:collection:nav
        :feature:collection:editor --> :feature:collection:nav
        :feature:file --> :feature:common
        :feature:folder --> :feature:common
        :feature:history --> :feature:common
        :feature:readlater --> :feature:common
        :feature:search --> :feature:common
        :feature:permission --> :feature:permission:nav
        :feature:permission --> :framework:permission
        :feature:settings --> :feature:settings:common
        :feature:settings --> :feature:settings:nav
        :feature:settings:display --> :feature:settings:common
        :feature:settings:display --> :feature:settings:nav
        :feature:settings:extension --> :feature:settings:common
        :feature:settings:extension --> :feature:settings:nav
        :feature:settings:folder --> :feature:settings:common
        :feature:settings:folder --> :feature:settings:nav
        :feature:settings:info --> :feature:settings:common
        :feature:settings:info --> :feature:settings:nav
        :feature:settings:info --> :feature:tutorial:nav
        :feature:settings:security --> :feature:settings:common
        :feature:settings:security --> :feature:settings:nav
        :feature:settings:security --> :feature:authentication:nav
        :feature:settings:viewer --> :feature:settings:common
        :feature:settings:viewer --> :feature:settings:nav
        :feature:tutorial --> :feature:tutorial:nav
    end

    subgraph domain [domain - Core & Application]
        :domain:usecase --> :domain:repository
        :domain:usecase --> :domain:service
        :domain:usecase --> :domain:model
        :domain:repository --> :domain:model
        :domain:service --> :domain:model
    end

    subgraph data [data - Infrastructure]
        :data:coil --> :domain:repository
        :data:coil --> :framework:common
        :data:coil --> :framework:startup
        :data:database --> :domain:repository
        :data:database --> :domain:service
        :data:database --> :framework:common
        :data:datastore --> :domain:repository
        :data:datastore --> :framework:common
        :data:datastore --> :framework:startup
        :data:reader:document --> :data:storage
        :data:reader:zip --> :data:storage
        :data:storage:device --> :data:storage
        :data:storage:smb --> :data:storage
        :data:storage --> :domain:repository
        :data:storage --> :domain:service
    end

    subgraph framework [framework - UI & Platform Infrastructure]
        :framework:designsystem --> :domain:model
        :framework:ui --> :framework:designsystem
        :framework:ui --> :framework:common
        :framework:ui --> :framework:navigation
        :framework:ui:preview --> :domain:model
        :framework:ui:preview --> :framework:designsystem
        :framework:ui:preview --> :framework:ui
        :framework:notification --> :framework:startup
        :framework:background
        :framework:navigation:processor
        :framework:permission
        :framework:test
    end

    :app:androidApp -. diSubprojects .-> feature
    :app:androidApp -. diSubprojects .-> data
    :app:androidApp -. diSubprojects .-> domain
    :app:androidApp -. diSubprojects .-> :app:sync
    :app:jvmApp -. diSubprojects .-> feature
    :app:jvmApp -. diSubprojects .-> data
    :app:jvmApp -. diSubprojects .-> domain
    :app:jvmApp -. diSubprojects .-> :app:sync
    :app:ios -. diSubprojects .-> feature
    :app:ios -. diSubprojects .-> data
    :app:ios -. diSubprojects .-> domain
    :app:ios -. diSubprojects .-> :app:sync

    feature --> :domain:usecase
    feature --> :framework:designsystem
    feature --> :framework:ui
    feature --> :framework:ui:preview
    feature --> :framework:navigation

    data --> domain
```

> `:core:logger` is a standalone dependency shared across modules and omitted from most edges for readability. `:feature:*:nav` modules only depend on lightweight navigation contracts (`:domain:model`, `:framework:navigation`, `:framework:navigation:processor`). Architecture rules are verified by `:konture-test`.

## Navigation graph

Screen transitions are tracked as `.nav` baseline files managed by `navgraph` across `:app:share` and `:feature:*:nav` modules.

- `./gradlew navCheck` verifies there is no baseline drift.
- `./gradlew navDump` updates `.nav` baseline files.
- `./gradlew exportNavDiffImage exportNavDiffHtml` exports navigation diffs as images or HTML.
