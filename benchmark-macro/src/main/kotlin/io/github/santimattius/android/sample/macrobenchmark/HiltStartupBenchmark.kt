package io.github.santimattius.android.sample.macrobenchmark

import androidx.benchmark.macro.ExperimentalMetricApi
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.TraceSectionMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class HiltStartupBenchmark {
    @get:Rule
    val benchmarkRule = MacrobenchmarkRule()

    @OptIn(ExperimentalMetricApi::class)
    @Test
    fun coldStartup() = benchmarkRule.measureRepeated(
        packageName = "io.github.santimattius.android.sample.benchmark",
        metrics = listOf(
            StartupTimingMetric(),
            TraceSectionMetric(
                sectionName = "hilt.inject MainActivity.members",
                label = "hiltMainActivityInjection",
                mode = TraceSectionMetric.Mode.Count,
            ),
        ),
        iterations = 5,
        startupMode = StartupMode.COLD,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
    }
}
