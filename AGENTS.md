# AGENTS.md

This document provides guidelines for the development and operation of the ComicViewer project (SSoT Master).
General agent rules and codes of conduct are defined in the `.agent/` directory.

## References
- **Code of Conduct / Rules (What):** See `.agent/rules/`
- **Skills (How):** See `.agents/skills/`

## Table of Contents

- [Project Overview](#project-overview)
- [Technology Stack](#technology-stack)
- [Environment Setup](#environment-setup)
- [Commands](#commands)
- [Testing](#testing)
- [Project Structure](#project-structure)
- [Code Style](#code-style)
- [Git Workflow](#git-workflow)
- [Boundaries](#boundaries)
- [Security Considerations](#security-considerations)
- [Release Process](#release-process)
- [Troubleshooting](#troubleshooting)

---

## Project Overview

ComicViewer is a multi-platform comic viewer application supporting Android, iOS, and JVM (Desktop). It is developed using Kotlin Multiplatform and provides a modern UI using Jetpack Compose.

### Key Features

- Multi-platform support (Android, iOS, JVM)
- High maintainability with modular architecture
- Support for local storage and network storage (SMB)
- Support for multiple file formats (archives, documents)

---

## Technology Stack

- **Kotlin Multiplatform**: Main programming language
- **Jetpack Compose**: UI framework (Android, JVM, iOS)
- **Kotlin**: 2.5.0
- **Gradle**: 9.9.4
- **Java**: 21 (Required)
- **Android SDK**: compileSdk 37 (minorApiLevel 1), targetSdk 37, minSdk 31
- **Modular Architecture**: feature/domain/data layer structure
- **Metro**: Dependency injection framework
- **Room 3**: Database (Kotlin Multiplatform: Android, iOS, JVM with `sqlite-bundled`)
- **Coil**: Image loading library

---

## Environment Setup

### Prerequisites

1. **Install Java 21 (Required)**
    - Will not work with Java 17.
    - Set the `JAVA_HOME` environment variable to your Java 21 installation path.
    - Verification command: `java -version` should display OpenJDK 21+.

2. **Android SDK**
    - API 37 (compileSdk)
    - Minimum API 31 (minSdk)
    - Android SDK Build-Tools

3. **Network Access**
    - Access to Google Maven repository (dl.google.com) is required.
    - Maven Central (repo1.maven.org)
    - Gradle Plugin Portal (plugins.gradle.org)

### Initial Setup

```bash
# Check if Java 21 is active
java -version

# Clone the repository
git clone https://github.com/SorrowBlue/ComicViewer.git
cd ComicViewer

# Grant permissions to the Gradle wrapper
chmod +x gradlew
```

---

## Commands

### Basic Build Commands

```bash
# Clean build
./gradlew clean build

# Build applications
./gradlew :app:androidApp:build :app:jvmApp:build

# Check all modules
./gradlew check
```

### Platform-Specific Builds

```bash
# Android Debug
./gradlew :app:androidApp:assembleDebug

# Android Release
./gradlew :app:androidApp:assembleRelease

# JVM
./gradlew :app:jvmApp:packageDistributionForCurrentOS
```

### Test Commands

```bash
# Run all tests
./gradlew allTests

# Run JVM tests across modules
./gradlew jvmTest

# Run Android host tests and app unit tests
./gradlew testAndroidHostTest :app:androidApp:testDebugUnitTest

# JVM app tests
./gradlew :app:jvmApp:jvmTest

# Test specific KMP modules
./gradlew :domain:model:jvmTest :data:database:jvmTest
./gradlew :data:database:testAndroidHostTest

# Architecture guardrail tests (Konture)
./gradlew :konture-test:test -Dorg.gradle.configureondemand=false
```

### Quality Check Commands

```bash
# Detekt (Static code analysis) - All platforms
./gradlew reportMerge

# Detekt for build-logic
./gradlew :build-logic:detektMain

# Android Lint - Debug
./gradlew :app:androidApp:lintDebug

# Android Lint - All build variants
./gradlew :app:androidApp:lintDebug
./gradlew :app:androidApp:lintInternal
./gradlew :app:androidApp:lintPrerelease
./gradlew :app:androidApp:lintRelease

# Version Catalog check
./gradlew checkVersionCatalog

# Conveyor OS-specific dependency / native binary check
./gradlew :app:jvmApp:inspectConveyorDependencies

# Navigation baseline drift check
./gradlew navCheck

# Update navigation baseline (.nav)
./gradlew navDump

# Export navigation diff image / html
./gradlew exportNavDiffImage exportNavDiffHtml
```

### Important Notices

- **NEVER cancel builds**: Make sure the timeout is set sufficiently long.
- **Network Access**: Access to Google Maven repositories is required. The build will fail in restricted environments.

---

## Code Style

### Basic Rules

1. **Kotlin Style Guide**
    - Follow Android's [Kotlin style guide](https://developer.android.com/kotlin/style-guide).
    - **Trailing commas** MUST always be used (arrays, function parameters, class declarations, etc.).
    - Function names: camelCase
    - Class names: PascalCase

2. **Package Structure**
    - All packages must use the `com.sorrowblue.comicviewer.*` prefix.
    - Include a newline at the end of every file.
    - Follow ktlint `android_studio` import ordering (enforced by detekt).

### Compose-Specific Rules

```kotlin
// ✅ Correct Example
@Composable
fun ScreenContent(
    title: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Prioritize Material3 components
    Button(
        onClick = onAction,
        modifier = modifier,
    ) {
        Text(text = title)
    }
}

// ❌ Avoid (No trailing commas)
@Composable
fun ScreenContent(
    title: String,
    onAction: () -> Unit
) {
    // ...
}
```

- Use named parameters for `@Composable` functions.
- Utilize default arguments and trailing lambdas.
- Prioritize Material3 components.
- Provide UI component previews using the `@Preview` annotation.
- Follow Compose naming conventions: `ScreenContent`, `ScreenState`, etc.
- Use Material3 Adaptive components for Android.
- Minimize recompositions through proper state management.

### Documentation Requirements

```kotlin
/**
 * Add KDoc comments to public APIs.
 *
 * @param userId User ID
 * @return User information
 */
fun fetchUser(userId: String): User {
    // Use Japanese or English comments for complex logic
    // Retrieve user information from the database
    return database.getUser(userId)
}

// TODO(username): Clearly specify the owner for planned features
```

- **Public APIs**: Add KDoc comments to all public functions and classes (must be written in English).
- **Complex Logic**: Add explanatory comments for business logic.
- **TODO**: Include owner information.
- **Architectural Decisions**: Document multi-platform expect/actual implementations.

---

## Testing

### Testing Standards

1. **Unit tests must be included for all new features.**
2. **Use Compose Testing Framework for UI tests.**
3. **Place test files in the same package structure as source files.**
4. **Use test doubles to mock external dependencies.**
5. **Test multi-platform code across all target platforms.**

### Test File Structure

Modules use Kotlin Multiplatform source sets:

```
src/
  commonMain/kotlin/com/sorrowblue/comicviewer/...
  commonTest/kotlin/com/sorrowblue/comicviewer/...
  androidMain/kotlin/...
  androidHostTest/kotlin/...
  androidDeviceTest/kotlin/...
  jvmMain/kotlin/...
  jvmTest/kotlin/...
  iosMain/kotlin/...
  iosTest/kotlin/...
  noAndroid/kotlin/...
  noAndroidTest/kotlin/...
```

### Verification Scenarios

#### Android Verification

1. Run `./gradlew :app:androidApp:assembleDebug :app:androidApp:testDebugUnitTest`
2. Run `./gradlew :app:androidApp:lintDebug`
3. If there are UI changes, manually test core user flows.

#### JVM Verification

1. Run `./gradlew :app:jvmApp:packageDistributionForCurrentOS`
2. Test desktop-specific features (window management, filesystem access).
3. Verify multi-platform code works across all targets.

#### Cross-Platform Verification

1. Run `./gradlew reportMerge`
2. Run `./gradlew :domain:model:jvmTest :data:database:jvmTest :data:database:testAndroidHostTest`
3. Run `./gradlew :konture-test:test -Dorg.gradle.configureondemand=false`
4. Verify expect/actual implementations function correctly.

---

## Security Considerations

### Mandatory Checklist

1. **Input Validation**
    - Implement validation for all user inputs.
    - Prevent SQL Injection, XSS, and other attacks.

2. **Null Safety**
    - Leverage Kotlin's null safety features.
    - Design code with nullability in mind.

3. **External Libraries**
    - Use the latest stable versions.
    - Periodically check for known vulnerabilities.

4. **API Communication**
    - Include proper error handling.
    - Encrypt sensitive data in transit.

5. **Lifecycle Management**
    - Implement appropriate lifecycle management for Android.
    - Avoid memory leaks.

6. **Secret Management**
    - NEVER commit secrets (keys, tokens, passwords) to source code.
    - Use environment variables or GitHub Secrets.

### Secrets Used in GitHub Actions

**Android Signing**
- `ANDROID_STORE_FILE_BASE64`: Android keystore file (Base64-encoded)
- `ANDROID_STORE_PASSWORD`: Keystore password
- `ANDROID_KEY_ALIAS`: Key alias
- `ANDROID_KEY_PASSWORD`: Key password

**Google Play Console**
- `GOOGLE_WORKLOAD_IDENTITY_PROVIDER`: Google Cloud Workload Identity provider
- `GOOGLE_SERVICE_ACCOUNT`: Service account for Play Console access
- `PLAY_CONSOLE_DEVELOPER_ID`: Play Console developer ID (for console links)
- `PLAY_CONSOLE_APP_ID`: Play Console app ID (for console links)

**Desktop / Conveyor**
- `CONVEYOR_SIGNING_KEY`: Signing key for Conveyor packages

**Microsoft Store**
- `MS_STORE_TENANT_ID`: Microsoft Entra tenant ID
- `MS_STORE_CLIENT_ID`: Client ID for Microsoft Store submission API
- `MS_STORE_CLIENT_SECRET`: Client secret for Microsoft Store submission API
- `MS_STORE_APP_ID`: Microsoft Store app ID
- `MS_STORE_IDENTITY_NAME`: MSIX identity name
- `MS_STORE_PUBLISHER`: MSIX publisher
- `MS_STORE_PUBLISHER_DISPLAY_NAME`: MSIX publisher display name
- `MS_STORE_TEST_FLIGHT_ID`: Microsoft Store Test Flight ID

**Notifications**
- `DISCORD_WEBHOOK`: Webhook URL for Discord notifications

**Gemini Renovate Investigation**
- `GEMINI_SERVICE_ACCOUNT`: GCP service account for Vertex AI
- `GOOGLE_CLOUD_PROJECT`: GCP project ID
- `GEMINI_FREE_API_KEY`: AI Studio free-tier API key
- `GEMINI_API_KEY`: Fallback Gemini API key
- `GEMINI_RENOVATE_GH_PAT`: GitHub token for Renovate PR inspection

---

## Git Workflow

### Branch Naming Conventions

Convention: `[type]/[issue-number]-[brief-description-of-issue]`

**Types:**

- `feature/`: New features
- `enhancement/`: Improvements to existing features
- `refactor/`: Code improvements (no functional changes)
- `fix/`: Bug fixes
- `doc/`: Documentation creation, modifications, or additions
- `dependencies/`: Dependency updates
- `chore/`: Build, CI/CD, utility changes, etc.

**Examples:**

```
feature/123-add-bookmark-feature
fix/456-crash-on-startup
doc/789-update-readme
```

### Commit Message Standards

Follow `.agent/rules/git-commit-rules.md`:

- **Written in English**
- **Single-line Conventional Commits subject only** (no body or footer)
- **Max 50 characters**, no trailing period, no emoji
- **Breaking changes**: append `!` after the type (e.g., `feat!:`, `fix!:`)

**Format:**

```
<type>[optional scope]: <description>
```

**Types:**

`feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `chore`, `build`, `ci`, `revert`

**Example:**

```
feat(book): add reading progress bookmark
```

### Issue & PR Language Guidelines

- **Issue Title**: Written in English
- **Issue Description & Comments**: Written in Japanese
- **PR Title**: Written in English
- **PR Description & Comments**: Written in Japanese
- **Conversations & Communication**: Conducted in Japanese

### Pre-PR Checklist

Execute the following before committing:

```bash
# 1. Static code analysis
./gradlew reportMerge
./gradlew :build-logic:detektMain

# 2. Version Catalog check
./gradlew checkVersionCatalog

# 3. Lint check
./gradlew :app:androidApp:lintDebug

# 4. Run tests
./gradlew allTests
./gradlew :konture-test:test -Dorg.gradle.configureondemand=false

# 5. Navigation baseline check
./gradlew navCheck
```

### Writing PR Descriptions

1. Clearly describe the **summary of changes**.
2. Include the **related issue number** (`Fixed #123`).
3. Describe the **testing method**.
4. Include **screenshots** (if there are UI changes).
5. Specify any **breaking changes**.

**Template Example:**

```markdown
## Changes
Implemented the bookmark feature.

## Related Issues
Fixed #123

## Testing Method
1. Launch the app
2. Open a comic
3. Tap the bookmark button
4. Verify the bookmark is saved

## Screenshots
(If applicable)

## Checklist
- [x] Detekt executed
- [x] Lint executed
- [x] Tests executed
- [x] Navigation baseline checked
- [x] Documentation updated
```

### Label Management

- **Issue**: Select appropriate labels from those defined in `.github/labels.yml`.
- **PR**: Automatically synced by `.github/workflows/labeler.yml` (Release Drafter autolabeler) and validated against `.github/release-drafter.yml` by `.github/workflows/check-pr.yml`.

### Quality Gates

All PRs must pass:

1. **Lint**: Android Lint (`lintDebug`, plus `lintInternal` / `lintPrerelease` / `lintRelease` on full checks)
2. **Detekt**: Static code analysis (`reportMerge`, `:build-logic:detektMain`)
3. **VersionCatalog**: Version catalog validation (`checkVersionCatalog`)
4. **Test**: `jvmTest`, `testAndroidHostTest`, `:app:androidApp:testDebugUnitTest`, `:konture-test:test`, and instrumentation tests via apksim (full checks or DB changes)
5. **Build**: Android (`assemblePrerelease`), JVM / Conveyor, and iOS checks
6. **NavCheck**: Navigation baseline drift check (`navCheck`)
7. **Dependency Drift**: Cross-OS JVM dependency and native binary check (`.github/workflows/check-dependency-drift.yml`, when dependency files change or on full checks)

These are executed automatically via `.github/workflows/lint-test-build.yml`.

---

## Boundaries

This section defines boundary conditions to accelerate decision-making during implementation.

### Always

- Add or update tests corresponding to modified code.
- Run quality checks (detekt/lint/test) listed in `AGENTS.md` before creating a PR.
- Adhere to module dependency rules (feature/domain/data/framework).

### Ask First

- Add new dependency libraries or plugins.
- Make changes affecting public APIs, database schemas, or CI configurations.
- Undertake large-scale refactoring or module reorganization.

### Never

- Commit secrets (keys, tokens, passwords) to source code.
- Merge without resolving deleted tests.
- Add direct dependencies between feature modules.
- Perform automated device operations (tap, swipe, key events, screenshots, screen recording, etc.) without explicit user permission.

---

## Project Structure

Detailed module configuration tables and Mermaid dependency diagrams are defined in the repository's **[README.md](./README.md#module-configuration)**.
To prevent duplicate management of information, system architecture and module structure details are centralized (SSoT) in `README.md`.

### Dependency Rules (Onion Architecture)

- **All dependencies point inward toward the Domain Model (Core).**
- **Domain layer MUST NOT depend on outer layers (Presentation, Infrastructure, Framework).**
- **Use cases (Application layer) orchestrate domain logic and repository abstractions.**
- **Upper layers can depend on lower layers.**
- **Minimize dependencies between layers at the same level.**
- **Avoid direct dependencies between feature modules (implement screen transitions using Compose Navigation and NavKey).**

Refer to [README.md](./README.md#module-dependencies) for the detailed module dependency diagram and Onion Architecture mapping.

### Common Development Tasks

#### Adding a New Feature

1. Create a feature module in the `feature/` directory.
2. Define domain models in `domain/model/`.
3. Implement use cases in `domain/usecase/`.
4. Add data layer components in `data/`.
5. Always run `./gradlew reportMerge` after making changes.

#### Modifying Existing Features

1. Check dependencies in the module dependency diagram in README.md.
2. Update corresponding test files using the same package structure.
3. Run lint and test commands for the affected modules.
4. Verify compatibility for both Android and JVM.

#### Database Modifications

1. Room database files are located in `data/database/`.
2. Always create a migration script for schema changes.
3. Test migrations with `./gradlew :data:database:jvmTest :data:database:testAndroidHostTest` (and `:data:database:packageAndroidDeviceTest` for device instrumentation tests).
4. Update the database version in configuration.

### Platform-Specific Considerations

#### Android

- Account for Android Lifecycle in all implementations.
- Use Material3 Adaptive components.
- Adhere to Android resource naming conventions with appropriate modifiers.
- Ensure proper lifecycle management of Activities and Compose lifecycles.

#### iOS

- Use the expect/actual pattern for platform-specific implementations.
- Consider the iOS Human Interface Guidelines.
- Ensure all expect declarations have corresponding actual implementations.

#### JVM

- Consider desktop-specific UI patterns (menu bars, keyboard shortcuts).
- Implement appropriate window management.
- Test desktop-specific features such as filesystem access.

---

## Release Process

### Automated Release Flow

ComicViewer employs an automated release process driven by GitHub Actions.

#### 1. Release Drafter

`.github/workflows/release-drafter.yml` runs on `workflow_run` after `Lint, Test, and Build` succeeds on `main`, and automatically updates both stable and beta draft releases from merged Pull Requests and direct commits. PR label syncing is handled separately by `.github/workflows/labeler.yml`, and PR rule validation by `.github/workflows/check-pr.yml`.

#### 2. Release Workflow

`.github/workflows/release.yml` runs when a release is published (or manually via `workflow_dispatch`):

- `verify-ci`: Checks the `lint-test-build.yml` status for the target commit. If CI did not run or failed, it reverts the release back to draft and deletes the tag.
- `android-publish`: Builds the release AAB with `bundleRelease` and uploads it as a `draft` to the Google Play `beta` track (if the tag contains `beta`) or `production` track.
- `windows-publish`: Builds a Windows MSIX package with Conveyor and publishes it to Microsoft Store (`production` and/or `test-flight`).
- `jvm-publish`: Builds Linux and macOS installers plus the download site with Conveyor and uploads them to the GitHub Release.
- `trigger-pages`: Dispatches `.github/workflows/gh-pages.yml` to deploy Dokka, Jekyll docs, and the download site to GitHub Pages.
- `notify-release`: Sends success or failure notifications to Discord.

#### 3. Internal Release Workflow

`.github/workflows/internal-release.yml` runs after `Lint, Test, and Build` succeeds on `main` when the commit message contains `Internal-release: true` (or manually via `workflow_dispatch` with `platform` set to `all`, `android`, or `windows`). It publishes `bundleInternal` to Google Play Internal App Sharing and the Windows MSIX build to Microsoft Store Test Flight.

### Version Control & Versioning

#### Android (`comicviewer.primitive.android-version-name-code`)

- `debug`: `versionName = "0.0.0-debug"`, `versionCode = 1`.
- Non-debug variants:
  - `versionName`: Retrieved via `GitPlaneTagValueSource` (`git describe --tags --abbrev=1`, fallback `v0.0.0`).
  - `versionCode`: Computed via `AndroidVersionCodeValueSource` as `2000100 + <total git tag count>` (fallback `2000100`).

#### JVM (`comicviewer.primitive.jvm-app-version`)

- Retrieved via `GitTagValueSource` (latest non-beta tag matching `v[0-9]*.[0-9]*.0`).
- Converted to `MAJOR.MINOR.BUILD` by `VersionUtils.extractPackageVersion` (when commits exist past the tag, `BUILD` is `1000 + distance`).

### Release Procedure

1. **Development & PR Creation**
2. **Wait for `Lint, Test, and Build` on `main` to pass** (updates draft releases via Release Drafter).
3. **Verify and edit the draft release** with the appropriate Git tag (e.g., `v0.1.0-beta.1`, `v0.1.0`).
4. **Publish the release on GitHub.**
5. **`release.yml` verifies CI and runs Android, Windows, JVM publishing, GitHub Pages deployment, and Discord notification.**

For details, refer to [docs/release-automation.md](./docs/release-automation.md).

---

## Troubleshooting

### Detekt Failures

**Common issues:**

- **Missing trailing commas**: Add a comma after the last element/parameter of collections and functions.
- **Import ordering**: Reorder imports using IDE tools.
- **Complex functions**: Break down functions exceeding complexity thresholds.

### Android Lint Failures

**Common issues:**

- **API Level Issues**: Check compatibility between minimum SDK (31) and target SDK (37).
- **Resource Naming**: Adhere to Android naming conventions for drawables, strings, and layouts.
- **Hardcoded Strings**: Extract strings to appropriate resources in the values folder.
- **Lifecycle Issues**: Ensure proper lifecycle management in Activities and Compose lifecycles.

### Multiplatform Issues

**Common issues:**

- **Expect/Actual Mismatch**: Ensure all expect declarations have corresponding actual implementations.
- **Platform-Specific APIs**: Use appropriate expect/actual patterns for platform differences.
- **Dependency Conflicts**: Check the Version Catalog for compatible multi-platform library versions.
- **Build Variant Issues**: Test changes across both Android and JVM targets.

### Module Dependency Issues

**Common issues:**

- **Circular Dependencies**: Refer to the module dependency diagram in README.md.
- **API Changes**: Update all dependent modules when changing public APIs.
- **Version Conflicts**: Use Version Catalog to maintain consistent dependency versions.
- **Missing Dependencies**: Add required dependencies to the source sets of all affected platforms.

### Performance Issues

**Common issues:**

- **Build Times**: Use Gradle daemon, configuration cache, and parallel builds (enabled by default).
- **Memory Errors**: If build fails with OOM, increase heap size in gradle.properties.
- **Cache Issues**: Clear the build cache with `./gradlew clean` if unexpected behavior occurs.
- **Network Timeouts**: Check corporate proxy settings for repository access.

### Build Environment Issues

#### Network Requirements

- Access to Google Maven repository (dl.google.com) is required.
- Builds will fail with "Plugin not found" errors in restricted environments.
- Corporate environments may require proxy configuration.

#### Alternative Verification in Restricted Environments

If network access is restricted:

- Review code changes manually against existing patterns in the codebase.
- Use locally available static analysis tools.
- Focus on consistent code style matching existing files.
- Test logic changes in isolation as much as possible.
- Validate against module dependency rules shown in README.md.

#### Common Build Failures

- **Network Connectivity**: Most common issue - check access to Google/Maven repositories.
- **Java Version Mismatch**: Ensure Java 21 is active rather than Java 17 or other versions.
- **Missing Android SDK**: Install Android SDK including API 37 and build tools.
- **Memory Issues**: Build requires sufficient memory (4GB+ recommended in gradle.properties).
- **Corrupted Gradle Cache**: Run `./gradlew clean` if the build behaves unexpectedly.

---

## References & Resources

### Official Documentation

- [Android Developers](https://developer.android.com/) - Official guidelines for Android development
- [Jetpack Compose](https://developer.android.com/jetpack/compose) - Compose development guide
- [Kotlin Multiplatform](https://kotlinlang.org/lp/multiplatform/) - KMP official documentation
- [Material Design 3](https://m3.material.io/) - Material3 design system

### Project-Specific Documentation

- [README.md](./README.md) - Project overview and module dependency diagram
- [docs/release-automation.md](./docs/release-automation.md) - Detailed release process
- [.github/copilot-instructions.md](./.github/copilot-instructions.md) - General instructions for GitHub Copilot (What)

### Configuration Files

- `gradle/libs.versions.toml` - Centralized dependency versions
- `gradle.properties` - Gradle and build configuration
- `settings.gradle.kts` - Multi-module project settings

---
