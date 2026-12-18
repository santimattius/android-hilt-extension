package io.github.santimattius.android.hilt.benchmark

import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tracing.DelicateTracingApi
import androidx.tracing.Trace
import androidx.tracing.Tracer
import io.github.santimattius.android.hilt.trace.HiltTrace
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cost of the opt-in system trace bridge on the traced call path, with the in-process category
 * disabled:
 *
 * - [bridgeOff]: the default; `begin` pays one extra volatile read.
 * - [bridgeOnWithoutSession]: the bridge is on but `Trace.isEnabled()` is false, so it pays the
 *   platform check on every call and builds no label.
 *
 * - [bridgeOnWithSession]: opt in to measuring while a host-started Perfetto session records app slices.
 *
 * Compare the medians with `DisabledCategoryBenchmark.baseline`. Only a physical-device run is a
 * measurement; see docs/BENCHMARK.md.
 */
@OptIn(DelicateTracingApi::class)
@RunWith(AndroidJUnit4::class)
class SystemTraceBridgeBenchmark {

    @get:Rule
    val benchmarkRule = BenchmarkRule()

    @After
    fun restoreDefault() {
        HiltTrace.setSystemTraceEnabled(false)
    }

    @Test
    fun bridgeOff() {
        HiltTrace.setSystemTraceEnabled(false)
        assertNoTracing()
        var seed = 0
        benchmarkRule.measureRepeated { seed = CallPaths.instrumented(seed + 1) }
        check(seed != Int.MIN_VALUE) // keep the result live
    }

    @Test
    fun bridgeOnWithoutSession() {
        HiltTrace.setSystemTraceEnabled(true)
        assertNoTracing()
        var seed = 0
        benchmarkRule.measureRepeated { seed = CallPaths.instrumented(seed + 1) }
        check(seed != Int.MIN_VALUE)
    }

    @Test
    fun bridgeOnWithSession() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("hiltBridgeActive") == "true")
        assertFalse(Tracer.global.isCategoryEnabled(CallPaths.CATEGORY))
        assertTrue("Start a Perfetto session targeting the benchmark APK first.", Trace.isEnabled())
        HiltTrace.setSystemTraceEnabled(true)
        var seed = 0
        Trace.beginSection("Hilt bridge benchmark")
        try {
            benchmarkRule.measureRepeated { seed = CallPaths.instrumented(seed + 1) }
        } finally {
            Trace.endSection()
        }
        assertTrue("The Perfetto session stopped during the benchmark.", Trace.isEnabled())
        check(seed != Int.MIN_VALUE)
    }

    private fun assertNoTracing() {
        assertFalse(Tracer.global.isCategoryEnabled(CallPaths.CATEGORY))
        assertFalse("A system trace session is running; the case would measure something else.", Trace.isEnabled())
    }
}
