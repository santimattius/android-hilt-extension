plugins {
    id("com.android.test") // AGP is already on the build classpath.
}

val androidTargetSdkVersion: String by project

android {
    namespace = "io.github.santimattius.android.sample.macrobenchmark"
    compileSdk = androidTargetSdkVersion.toInt()
    targetProjectPath = ":app"
    experimentalProperties["android.experimental.self-instrumenting"] = true

    defaultConfig {
        minSdk = 29 // Shell profiling of non-debuggable apps requires Android 10.
        targetSdk = androidTargetSdkVersion.toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        create("benchmark") {
            isDebuggable = true
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

androidComponents {
    beforeVariants(selector().all()) { it.enable = it.buildType == "benchmark" }
}

// The test installs the already-built app APK; it does not consume the app's runtime libraries.
configurations.configureEach {
    if (name == "benchmarkTestedApks") isTransitive = false
}

dependencies {
    implementation(libs.androidx.benchmark.macro.junit4)
    implementation(libs.androidx.junit)
    implementation(libs.androidx.test.runner)
}
