plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.androidx.baselineprofile)
}

android {
    namespace = "dev.paperreader.baselineprofile"
    buildToolsVersion = libs.versions.buildTools.get()
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        testInstrumentationRunnerArguments["targetAppId"] = "dev.paperreader.app.benchmark"
    }

    targetProjectPath = ":app"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

baselineProfile {
    useConnectedDevices = true
}

dependencies {
    add("androidLintTool", platform(libs.bouncycastle.bom))
    add("androidLintTool", platform(libs.guava.bom))
    constraints {
        add("androidLintTool", libs.commons.lang3)
        add("androidLintTool", libs.httpclient)
    }
    implementation(platform(libs.wire.bom))
    implementation(libs.androidx.test.junit)
    implementation(libs.androidx.benchmark.macro.junit4)
}
