plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

apply(from = rootProject.file("gradle/jacoco-android.gradle.kts"))

android {
    buildToolsVersion = libs.versions.buildTools.get()
    namespace = "dev.paperreader.logic"
    compileSdk {
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        minSdk = libs.versions.minSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        debug {
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
        }
    }

    testCoverage {
        jacocoVersion = libs.versions.jacoco.get()
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.all {
            it.useJUnitPlatform()
            if (!providers.gradleProperty("paperReaderStress").isPresent) {
                it.exclude("**/*LincheckTest*")
            }
            it.systemProperty(
                "robolectric.dependency.repo.url",
                providers.gradleProperty("paperreader.mavenCentralMirror").get(),
            )
        }
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    add("androidLintTool", platform(libs.bouncycastle.bom))
    add("androidLintTool", platform(libs.guava.bom))
    constraints {
        add("androidLintTool", libs.commons.lang3)
        add("androidLintTool", libs.httpclient)
    }
    implementation(project(":extension-api"))
    api(libs.kotlinx.coroutines.core)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    implementation(libs.androidx.core)
    ksp(libs.androidx.room.compiler)
    ksp(platform(libs.guava.bom))

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.serialization.protobuf)
    implementation(libs.okhttp)
    implementation(libs.jsoup)
    implementation(libs.tink)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit)
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.jazzer.junit)
    testRuntimeOnly(libs.junit.vintage.engine)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.lincheck)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockwebserver)

    androidTestImplementation(libs.androidx.test.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.room.testing)
}
