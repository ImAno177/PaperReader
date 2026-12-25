import org.gradle.testing.jacoco.plugins.JacocoPluginExtension
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.testing.jacoco.tasks.JacocoReport

apply(plugin = "jacoco")

val jacocoVersion = extensions.getByType<VersionCatalogsExtension>()
    .named("libs").findVersion("jacoco").get().requiredVersion

configure<JacocoPluginExtension> {
    toolVersion = jacocoVersion
}

val generatedAndroidClasses = listOf(
    "**/R.class",
    "**/R$*.class",
    "**/BuildConfig.*",
    "**/Manifest*.*",
    "**/*\$\$serializer.class",
    "**/*\$\$serializer\$*.class",
    "**/ComposableSingletons\$*.class",
    "**/*_Impl.class",
    "**/*_Impl$*.class",
    "**/IPaperSource*.class",
    "**/IPaperTheme*.class",
    "**/IPaperReadableDocumentCallback*.class",
)

val productionSources = files(
    "src/main/java",
    "src/main/kotlin",
)
val productionClasses = files(
    fileTree(layout.buildDirectory.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes")) {
        exclude(generatedAndroidClasses)
    },
    fileTree(layout.buildDirectory.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")) {
        exclude(generatedAndroidClasses)
    },
)
val unitCoverageData = fileTree(layout.buildDirectory) {
    include("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec")
}

tasks.register<JacocoReport>("jacocoDebugUnitTestReport") {
    group = "verification"
    description = "Generates line and branch coverage for debug unit tests."
    dependsOn("testDebugUnitTest")

    reports {
        html.required.set(true)
        xml.required.set(true)
        csv.required.set(true)
        html.outputLocation.set(layout.buildDirectory.dir("reports/jacoco/debug/html"))
        xml.outputLocation.set(layout.buildDirectory.file("reports/jacoco/debug/jacoco.xml"))
        csv.outputLocation.set(layout.buildDirectory.file("reports/jacoco/debug/jacoco.csv"))
    }

    sourceDirectories.setFrom(productionSources)
    classDirectories.setFrom(productionClasses)
    executionData.setFrom(unitCoverageData)
}
