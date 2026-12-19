package io.github.santimattius.android.sample

import android.app.Application
import android.content.pm.ApplicationInfo
import dagger.hilt.android.HiltAndroidApp
import io.github.santimattius.android.hilt.trace.HiltTrace

/** Hilt entry point of the sample; the generated component is what the Hilt Trace plugin instruments. */
@HiltAndroidApp
class SampleApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Mirror Hilt slices to Perfetto in debug and in the profileable benchmark build.
        HiltTrace.setSystemTraceEnabled(
            BuildConfig.BENCHMARK_SYSTEM_TRACE ||
                applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0,
        )
    }
}
