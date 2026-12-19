# Disabled-category microbenchmark

The `:benchmark-micro` module holds a Jetpack Microbenchmark (`androidx.benchmark:benchmark-junit4`) that compares two call paths while a trace category is **disabled**:

- `CallPaths.baseline`: the work only.
- `CallPaths.instrumented`: `HiltTrace.begin`, the same work, `HiltTrace.end` in a `finally`. This is the shape of the code Hilt Trace generates around a creation case.

The difference between the two medians is the cost of the disabled-category check. The module is never published and nothing depends on it.

## What is proved

- The instrumented path returns the same result as the baseline, and `begin` returns `null` for the benchmarked category when no driver is installed (`CallPathsTest`, JVM unit test).
- The benchmark and its APK compile and package (`:benchmark-micro:assembleMicrobenchmark`).

## System trace bridge cases

`SystemTraceBridgeBenchmark` (same module, same `CallPaths.instrumented` shape) covers the paths the opt-in system trace bridge adds, with the in-process category disabled:

- `bridgeOff`: the default; one extra volatile read in `begin`.
- `bridgeOnWithoutSession`: the bridge is on and `Trace.isEnabled()` is false, so each call pays the platform check and builds no label.

- `bridgeOnWithSession`: the bridge builds a label and calls the platform to record a slice. This case requires a host-started Perfetto session and the `hiltBridgeActive=true` instrumentation argument. It is skipped by default; the other two cases reject active tracing.

### Physical-device bridge results (2026-12-18)

Moto G05, Android 15, `speed` AOT, CPU locked, charging, battery temperature 29–30 °C. Five rounds per case, 50 timing samples per round, no suppressed checks. Values are the median and range of the five round medians for one synthetic begin/work/end operation.

| Case | Median (ns) | Round range (ns) | Extra vs. baseline (ns) |
|---|---:|---:|---:|
| Work only (`baseline`) | 4.62 | 4.59–4.65 | — |
| Bridge off | 23.03 | 21.95–23.48 | 18.42 |
| Bridge on, no session | 52.17 | 52.00–58.62 | 47.55 |
| Bridge on, Perfetto recording | 7,162.85 | 7,139.51–7,203.57 | 7,158.23 |

The first two overheads are medians of same-round differences. Turning the bridge on without a session added 30.18 ns versus bridge off (round range: 28.56–35.59 ns). The active-session overhead compares medians from separate series on the same device; it includes recording and is not paired with a bridge-off run under capture.

The active captures contained 560,300–650,000 completed Hilt slices per measured window, with slices in every tenth of each window and no reported ftrace, packet, or per-buffer loss. Perfetto's service-wide pre-buffer discard counter was 227–235; it is not session-specific. These figures describe one device and a synthetic loop, not app startup or a universal per-call cost.

### Run with Perfetto active

Build, install, and `speed`-compile the test APK as described below. Set `SERIAL` to the physical device serial, then run only the opt-in method while the host-started session is active:

```sh
PKG=io.github.santimattius.android.hilt.benchmark.test
TEST=io.github.santimattius.android.hilt.benchmark.SystemTraceBridgeBenchmark#bridgeOnWithSession
TRACE=/data/misc/perfetto-traces/hilt-bridge.perfetto-trace
OUT=/sdcard/Android/media/$PKG/hilt-bridge
adb -s "$SERIAL" shell mkdir -p "$OUT"
PID=$(adb -s "$SERIAL" shell perfetto --background-wait --txt -c - -o "$TRACE" \
  < benchmark-micro/perfetto/bridge.pbtxt)
adb -s "$SERIAL" shell am instrument -w -e class "$TEST" \
  -e hiltBridgeActive true -e androidx.benchmark.killExistingPerfettoRecordings false \
  -e additionalTestOutputDir "$OUT" "$PKG/androidx.benchmark.junit4.AndroidBenchmarkRunner"
adb -s "$SERIAL" shell kill -TERM "$PID"
adb -s "$SERIAL" pull "$TRACE"
adb -s "$SERIAL" pull "$OUT"
```

Use distinct output paths for each round. Check for `OK (1 test)` and a 50-sample `timeNs` result. In Trace Processor, align AndroidX's monotonic `Benchmark Time` slice with the host trace using its `MONOTONIC` clock snapshot. Verify completed `hilt.create Benchmark` slices throughout that window on the benchmark thread, and check for ftrace overruns, packet loss, and per-buffer discards or overwrites. The service-wide discard counter alone does not identify loss in the current session.

The active-session result includes the cost of recording, so the delta versus no session is not a measurement of bridge instructions in isolation. Do not use emulator results for overhead estimates.

## Measured (by hand, 2026-11-15, not CI)

One physical moto g05, Android 15, `speed`-compiled, charging, 29 C, CPU locked; five full runs of the two benchmarks, 50 samples each:

| Path | Median per call |
|---|---|
| `baseline` (the work only) | 4.63 ns (spread of 0.04 ns across runs) |
| `instrumentedWithDisabledCategory` | 24.3 to 25.0 ns in three runs; 33.3 and 35.3 ns in two noisier runs |
| Difference | about 20 ns in the three clean runs, up to about 31 ns in the noisy ones |

The two noisy runs had maxima of 574 and 756 ns and about 0.07 allocations per iteration, which were not attributed; the three clean runs allocated nothing.

How it was run: an emulator was connected as well, so the APK from `:benchmark-micro:assembleMicrobenchmark` was installed with `adb -s <serial> install -t`, compiled with `adb -s <serial> shell cmd package compile -m speed -f <test package>` (the runner raises `NOT-AOT-COMPILED` otherwise) and run with `adb -s <serial> shell am instrument -w <test package>/androidx.benchmark.junit4.AndroidBenchmarkRunner`.

## What is not proved

- It is a synthetic call path with the shape of the generated code and a few instructions of work, not the generated Dagger code, and no tracing driver is installed.
- One device, one manual session; nothing from CI (the emulator smoke run is not a measurement).
- It says nothing by itself about the total effect on an app start; that is measured separately in the "App start" section below.

## Run

| Goal | Command |
|------|---------|
| Compile and package, no device | `./gradlew :benchmark-micro:assembleMicrobenchmark` |
| Run the JVM unit test | `./gradlew :benchmark-micro:testReleaseUnitTest` |
| Run on a connected device | `./gradlew :benchmark-micro:runMicrobenchmark` |

On an emulator the runner refuses to measure; for a smoke run only, add `-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR,NOT-AOT-COMPILED` (the emulator image is not `speed`-compiled, so the runner raises `NOT-AOT-COMPILED` as well). Do not quote emulator numbers.

## CI smoke run

The `benchmark-smoke` CI job runs `./gradlew microbenchmarkSmokeCi -PbenchmarkSmoke=true` on a Gradle Managed Device (`smoke`: Pixel 6, API 34, `aosp-atd`, same image as the instrumented jobs). The property sets the runner argument `androidx.benchmark.suppressErrors=EMULATOR,NOT-AOT-COMPILED` for that run only (the first CI run suppressed only `EMULATOR` and failed with `NOT-AOT-COMPILED`); without it the runner keeps refusing emulators. The report and any benchmark JSON are uploaded as the `benchmark-smoke-output` artifact.

**The CI run only proves that the benchmark executes end to end. Emulator timings are not a measurement of overhead**; the job reads no number and asserts no threshold. Status: the job passed in CI on PR #60 (device `smoke`, API 34): 2 tests, 0 failures, 0 skipped, and the JSON holds 50 runs for each of the two benchmarks. AndroidX prefixes the benchmark names with `EMULATOR_NOT-AOT-COMPILED_` to mark the suppressed errors. The first CI run failed on `NOT-AOT-COMPILED` alone, which is why that error is suppressed too. Not run locally (no emulator) and not run on a physical device; the repository records no figure from these runs.

The benchmark runs against the release build type of the module (`testBuildType = "release"`) so it is not debuggable.

## Capture Hilt traces with Macrobenchmark

Connect an unlocked Android 10+ device and run:

```sh
./gradlew :benchmark-macro:connectedBenchmarkAndroidTest
```

`HiltStartupBenchmark` cold-starts the sample five times, capturing one `.perfetto-trace` per iteration. The test uses a separate, non-debuggable, shell-profileable `:app:benchmark` APK with Hilt system tracing enabled. It installs as `io.github.santimattius.android.sample.benchmark`, alongside the regular sample. Leave `hiltTraceEnabled` at its default (`true`).

Find the traces and benchmark JSON under `benchmark-macro/build/outputs/connected_android_test_additional_output/`. Open a trace in [Perfetto](https://ui.perfetto.dev/) and search for `hilt.inject MainActivity.members` in the benchmark app process. The JSON reports `hiltMainActivityInjectionCount`; expect one injection per iteration. Expand that slice to inspect the bindings created during injection.

Use a physical device for timing. To check trace collection on an emulator only, append `-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR`.

## App start (instrumented vs uninstrumented sample)

`app/scripts/measure-startup.sh` measures the cold start (`am start -W`, `TotalTime`) of the sample on one device with and without the Hilt Trace instrumentation. Both builds are the `minified` build type (R8, non-debuggable, debug keystore), the same code, differing only in instrumentation: `-PhiltTraceEnabled=false` turns the plugin off (default is on).

### Measured (by hand, 2026-11-15, not CI)

One physical moto g05, Android 15, charging, both APKs `speed`-compiled, cold starts with `am start -W`, 6 blocks of 5 starts per variant with the first of each block discarded (24 measured per variant), variants interleaved:

| Build | n | Median `TotalTime` | p90 | Min | Max | IQR |
|---|---|---|---|---|---|---|
| `minified`, instrumented | 24 | 407.5 ms | 416 ms | 384 ms | 423 ms | 12 ms |
| `minified`, `-PhiltTraceEnabled=false` | 24 | 405.5 ms | 415 ms | 387 ms | 450 ms | 13.25 ms |

The medians differ by 2 ms (the instrumented build is the slower one) while the IQR of each variant is about 12 to 13 ms, so the difference is **within the noise of this run: no effect on app start can be claimed or ruled out at this resolution.** For scale, the per-call cost measured above is about 20 ns, so even a few hundred traced creations would add microseconds. The instrumentation does add code: the `classes.dex` of the instrumented build is 3,800 bytes larger (1,757,796 against 1,753,996 bytes; the APK file is the same size, 1,550,792 bytes, in both builds).

**Limits:** one device and one session; a 2 ms difference cannot be told from noise with 24 starts; it measures `am start -W` to the first activity, not the time to the first rendered frame or to a fully populated screen; the sample creates few bindings at start; no tracing driver is recording, which is the case this measurement is about.

Build both APKs (they share one output path, so copy the first before the second build):

```sh
./gradlew :app:assembleMinified
cp app/build/outputs/apk/minified/app-minified.apk /tmp/instrumented.apk
./gradlew -PhiltTraceEnabled=false :app:assembleMinified
cp app/build/outputs/apk/minified/app-minified.apk /tmp/plain.apk
```

Run (always pass the serial; `adb devices` lists it):

```sh
app/scripts/measure-startup.sh <adb-serial> /tmp/instrumented.apk instrumented /tmp/plain.apk plain [runs-per-block=5] [blocks=6]
```

The script installs each APK (`adb install -r`) and `speed`-compiles it before every block, then force-stops and starts the app with a 2 s pause. Variants alternate in blocks (A, B, A, B, ...) so thermal drift and background load hit both; the first start of each block is discarded as warm-up. Keep the device charging, screen on and idle, and run it a few times.

How to read it: per variant it prints `n`, `median`, `p90`, `min`, `max` and `iqr` of `TotalTime` in ms, then the difference of the medians. The last line says whether that difference is smaller than the larger IQR; if so it is within noise and no effect can be claimed. `app/scripts/test-measure-startup.sh` tests the statistics (`measure-startup.sh --stats`) without a device. Emulator numbers mean nothing.
