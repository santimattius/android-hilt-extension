# Setup

How to add Hilt Trace and the coroutine helpers to an Android project, which versions are supported, and how to consume the artifacts from Maven Central. Related: [Tracing](TRACING.md), [Coroutines](COROUTINES.md), [Limitations](LIMITATIONS.md).

> [!NOTE]
> `1.0.0` is the first stable release. It is temporarily available from JitPack only; Maven Central publication is blocked until the Central file-count quota resets (2027-01-01), after which the same version is published there. See [Consuming the artifacts](#consuming-the-artifacts).

## Requirements

| Item | Version used by this repository | Source |
|------|---------------------------------|--------|
| Android Gradle Plugin | 9.5.0 | `gradle/libs.versions.toml` |
| Kotlin | 2.4.21 | `gradle/libs.versions.toml` |
| KSP | 2.3.13 (KSP only, no kapt) | `gradle/libs.versions.toml` |
| Hilt / Dagger | 2.60.1 | `gradle/libs.versions.toml` |
| androidx.tracing | 2.0.5 | `gradle/libs.versions.toml` |
| kotlinx-coroutines | 1.11.0 | `gradle/libs.versions.toml` |
| Gradle | 9.9.0 | `gradle/wrapper/gradle-wrapper.properties` |
| JDK | 25 runs the build; library bytecode targets 17 | `gradle/gradle-daemon-jvm.properties`, `build-logic` |
| `minSdk` / library `compileSdk` | 24 / 35 (the sample app compiles against 37) | `gradle.properties` |

Compatibility beyond this set is in [Supported toolchains](#supported-toolchains); anything not listed there has not been tested. Two couplings matter:

- **Hilt version.** The plugin rewrites the shape of classes that Hilt generates (`SwitchingProvider`, `Dagger*_HiltComponents_*CImpl`). The rewrite was verified against Hilt 2.60.1 output only. On another Hilt version an unrecognised shape is left unchanged with a warning, so you lose sections rather than the build.
- **androidx.tracing 2.x.** `hilt-trace-runtime` exposes `androidx.tracing:tracing` 2.0.5 as an `api` dependency. Tracing 1.x and 2.x share one coordinate, so Gradle upgrades a consumer that resolves 1.x.

## Supported toolchains

The artifacts are compiled with Kotlin language and API level 2.2 and their POMs depend on `kotlin-stdlib` 2.2.21, so a consumer does not need the Kotlin version this repository builds with. The `compat` CI job builds a minimal app against locally published artifacts and checks the debug dex for instrumentation and the release dex for none.

| Consumer toolchain | Status |
|--------------------|--------|
| AGP 9.1.1, Kotlin 2.2.21, KSP 2.3.13, Hilt 2.59.2 | Validated: debug and release build, debug instrumented, release not. The job counts `HiltTrace.begin` call sites only; slice names and the shapes in [Limitations](LIMITATIONS.md) are unverified on this Hilt. |
| AGP 9.1.1, Kotlin 2.2.21, KSP 2.3.13, Hilt 2.60.1 | Validated, same result. |
| AGP 9.5.0, Kotlin 2.4.21, Hilt 2.60.1 | This repository's own build (the sample app). |
| minSdk 23 consumer (AGP 9.1.1, Kotlin 2.2.21, Hilt 2.60.1) | Rejected by the manifest merger because the libraries declare minSdk 24. The compat job asserts this rejection; runtime behavior on API 23 is out of scope (see [Limitations](LIMITATIONS.md)). An evidence-only probe overrides the check in the throwaway consumer only (`COMPAT_API23_PROBE=build compat/run.sh 9.1.1 2.2.21 2.60.1 2.3.13 23` assembles it; locally verified); its run on an API 23 emulator is the `api23-probe` job, which passed in CI on PR #61 (3 tests, 0 failures: Hilt application, instrumented activity and `SuspendLazy` start on Android 6.0; no trace slice is asserted there). The published minSdk stays 24. `androidx.tracing` 2.0.5 itself is minSdk 23. |
| Anything below AGP 9.1.1 or Kotlin 2.2.21, other KSP or Hilt versions | Unverified. |

- **Supported range.** The supported combinations are exactly the `compat.yml` matrix (the two validated rows above); `scripts/check-supported-versions.sh` runs in CI and fails when this table and the matrix differ. A newer Hilt is unverified until it is added to both.
- **New Hilt releases.** The weekly `compat-latest.yml` workflow builds the consumer against the latest stable Hilt on Maven Central, and a red run is the signal; the monthly Dependabot PR is the second path. It opens no issue or PR. A scheduled workflow cannot be dispatched before it exists on the default branch, so its first run is pending until it has run on `main`.
- **Floor.** AGP 9.1.1 and Kotlin 2.2.21 are the lowest versions that were tried, not a proven minimum.
- **Hilt and Kotlin metadata.** Hilt 2.59.2 reads Kotlin metadata up to 2.3.0, so it works with consumers up to Kotlin 2.3. A Kotlin 2.4 consumer needs Hilt 2.60.1. This comes from Hilt, not from these artifacts.
- **KSP.** KSP 2.3.x is decoupled from the Kotlin version, so the same KSP release was used with Kotlin 2.2.21 and 2.4.21.
- **compileSdk.** The libraries compile against Android 35, so a consumer needs compileSdk 35 or later for them. This was checked with a consumer that uses `androidx.activity` 1.10.1 and `androidx.tracing` 2.0.5. Your other AndroidX dependencies may require a higher compileSdk on their own.

## Application module

The plugin applies to the application module only. It adds `hilt-trace-compiler` to the `ksp` configuration and `hilt-trace-runtime` to `implementation` itself, at the plugin's own version. The plugin marker is published to Maven Central, so add Maven Central to plugin resolution as well as dependency resolution in `settings.gradle.kts`:

```kotlin
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}
```

Then configure the application module:

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    id("io.github.santimattius.android.hilt.trace") version "1.0.0"
}

ksp {
    // Names this module's catalogue file; set it, or a hash-based name is generated with a warning.
    arg("hiltTrace.module", ":app")
}

dependencies {
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    // tracing-wire does not expose androidx.tracing on the compile classpath, so declare it explicitly.
    implementation(libs.androidx.tracing)
    // Writes Perfetto files; optional, see docs/TRACING.md.
    debugImplementation(libs.androidx.tracing.wire)
}
```

Optional plugin settings (defaults shown, from `HiltTraceExtension`):

```kotlin
hiltTrace {
    enabled.set(true)                              // false: no variant is instrumented
    variants.set(listOf("debug", "benchmark"))     // release is never part of the default
    traceMembersInjectors.set(false)               // true: also trace MembersInjector.injectMembers (see Tracing)
}
```

> [!NOTE]
> With the Compose compiler plugin on AGP 9.5.0 and Kotlin 2.4.21, the sample needed a workaround for `:generateDebugComposePreviewRunfiles`: see `unitTests.isIncludeAndroidResources` and `HasUnitTestBuilder.enableUnitTest` in `app/build.gradle.kts`. The failure is independent of Hilt Trace.

## Library module with Hilt code

A library's bindings, entry points and `@AndroidEntryPoint` classes reach the trace only if the library writes a catalogue. The app's plugin reads the catalogues of its runtime classpath (jars and class directories) at build time.

```kotlin
plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

ksp {
    arg("hiltTrace.module", ":lib")   // file name: META-INF/hilt-trace/_lib.json
}

dependencies {
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    ksp("io.github.santimattius.android:hilt-trace-compiler:1.0.0")
}
```

Do not apply the Gradle plugin to a library. Without the `ksp(...)` line the build still passes and the library's entry points are not instrumented. Ids that differ only by `:` versus `_` (`:a:b`, `:a_b`) write the same file name.

Evidence: `LibraryInstrumentationTest` builds a throwaway app with a library subproject using a hand-written class shaped like a generated provider. `RealHiltLibraryTest` builds a library processed by real Hilt and KSP and shows its binding instrumented in the app's debug dex, named from the library catalogue (`fixture.lib.LibService`), with its `@EntryPoint` accessor traced (see [Limitations](LIMITATIONS.md)). An Android library does not package KSP resources, so the plugin reads the library's `generated/ksp/<variant>/resources` in place.

## Coroutine helpers

```kotlin
dependencies {
    implementation("io.github.santimattius.android:hilt-coroutines-runtime:1.0.0")
}
```

The module brings `kotlinx-coroutines-core` and `hilt-android` as `api` dependencies. The app still needs Hilt and its compiler set up as above. Usage: [Coroutines](COROUTINES.md).

## Consuming the artifacts

| Situation | How |
|-----------|-----|
| Application plugin | Apply `io.github.santimattius.android.hilt.trace` at version `1.0.0`. The plugin adds the matching compiler and runtime coordinates automatically. |
| Library module with Hilt code | Add `io.github.santimattius.android:hilt-trace-compiler:1.0.0` to `ksp`. |
| Coroutine helpers | Add `io.github.santimattius.android:hilt-coroutines-runtime:1.0.0` to `implementation`. |
| This repository | `settings.gradle.kts` includes the plugin build, and `app/build.gradle.kts` substitutes the runtime and compiler coordinates with local projects so repository builds validate the current source, unless `-PsampleJitPackVersion` is set, which uses the hosted JitPack artifacts instead ([Verify](VERIFY.md)). |

### JitPack (available now for 1.0.0)

Until `1.0.0` reaches Maven Central, resolve it from JitPack. The Maven Central snippets above and the coordinates in the table apply once `1.0.0` is published there. Add JitPack, limited to its group, to both repository sets in `settings.gradle.kts`, and resolve the plugin implementation explicitly:

```kotlin
pluginManagement {
    resolutionStrategy.eachPlugin {
        if (requested.id.id == "io.github.santimattius.android.hilt.trace") {
            useModule("com.github.santimattius.android-hilt-extension:hilt-trace-gradle-plugin:v1.0.0")
        }
    }
    repositories {
        maven("https://jitpack.io") {
            content { includeGroup("com.github.santimattius.android-hilt-extension") }
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        maven("https://jitpack.io") {
            content { includeGroup("com.github.santimattius.android-hilt-extension") }
        }
        google()
        mavenCentral()
    }
}
```

Keep `id("io.github.santimattius.android.hilt.trace") version "1.0.0"` in the application module. For direct dependencies use `com.github.santimattius.android-hilt-extension:<artifact>:v1.0.0`, with `<artifact>` one of `hilt-trace-gradle-plugin`, `hilt-trace-compiler`, `hilt-trace-runtime` or `hilt-coroutines-runtime`; for example `ksp("com.github.santimattius.android-hilt-extension:hilt-trace-compiler:v1.0.0")` in a library module. Do not mix Central and JitPack copies of the same artifacts in one consumer. See [Publishing](PUBLISHING.md#jitpack-the-same-four-artifacts).

The current version, `libraryVersion` in `gradle.properties`, is `1.0.0`, the version the consumer snippets above use.
