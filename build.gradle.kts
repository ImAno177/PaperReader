buildscript {
    dependencies {
        classpath(platform(libs.bouncycastle.bom))
        classpath(platform(libs.guava.bom))
        constraints {
            classpath(libs.jose4j)
            classpath(libs.jdom2)
            classpath(libs.commons.lang3)
            classpath(libs.httpclient)
        }
    }
}

plugins {
    alias(libs.plugins.cyclonedx) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
}

tasks.register("hostUnitTest") {
    group = "verification"
    description = "Runs the deterministic JVM unit-test gate for every production module."
    dependsOn(
        ":extension-api:testDebugUnitTest",
        ":logic:testDebugUnitTest",
        ":app:testDebugUnitTest",
    )
}

abstract class CheckNoSourceComments : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    @TaskAction
    fun check() {
        val root = rootDirectory.get().asFile
        val violations = sources.files.sortedBy { it.path }.flatMap { file ->
            val text = file.readText().replace("\r\n", "\n")
            codeCommentOffsets(text, templates = file.extension == "kt" || file.extension == "kts").map { offset ->
                val line = text.substring(0, offset).count { it == '\n' } + 1
                "${file.relativeTo(root).invariantSeparatorsPath}:$line"
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Comments are not allowed in PaperReader sources:\n" + violations.joinToString("\n") +
                    "\nDelete each comment. Say what the code does through names, types, and small " +
                    "functions. Put lasting rationale, upstream sources, and trade-offs in docs/SPEC.md " +
                    "or docs/ARCHITECTURE.md. Record a security-scanner false positive as a dismissal " +
                    "with its reason in GitHub code scanning, not as an inline suppression.",
            )
        }
    }

    private fun codeCommentOffsets(text: String, templates: Boolean): List<Int> {
        val found = mutableListOf<Int>()
        val templateDepths = ArrayDeque<Pair<Int, Boolean>>()
        var inString = false
        var rawString = false
        var depth = 0
        var i = 0
        while (i < text.length) {
            if (inString) {
                when {
                    rawString && text.startsWith("\"\"\"", i) -> {
                        while (text.startsWith("\"\"\"\"", i)) i++
                        i += 3
                        inString = false
                    }
                    !rawString && text[i] == '\\' -> i += 2
                    !rawString && text[i] == '"' -> {
                        i++
                        inString = false
                    }
                    templates && text.startsWith("\${", i) -> {
                        templateDepths.addLast(depth to rawString)
                        depth = 0
                        inString = false
                        i += 2
                    }
                    else -> i++
                }
                continue
            }
            when {
                text.startsWith("//", i) -> {
                    found += i
                    i = text.indexOf('\n', i).let { if (it < 0) text.length else it }
                }
                text.startsWith("/*", i) -> {
                    found += i
                    var level = 1
                    i += 2
                    while (i < text.length && level > 0) {
                        when {
                            templates && text.startsWith("/*", i) -> { level++; i += 2 }
                            text.startsWith("*/", i) -> { level--; i += 2 }
                            else -> i++
                        }
                    }
                }
                text.startsWith("\"\"\"", i) -> { inString = true; rawString = true; i += 3 }
                text[i] == '"' -> { inString = true; rawString = false; i++ }
                text[i] == '\'' -> {
                    i++
                    while (i < text.length && text[i] != '\'') i += if (text[i] == '\\') 2 else 1
                    i++
                }
                templateDepths.isNotEmpty() && text[i] == '{' -> { depth++; i++ }
                templateDepths.isNotEmpty() && text[i] == '}' && depth > 0 -> { depth--; i++ }
                templateDepths.isNotEmpty() && text[i] == '}' -> {
                    val (outerDepth, outerRaw) = templateDepths.removeLast()
                    depth = outerDepth
                    rawString = outerRaw
                    inString = true
                    i++
                }
                else -> i++
            }
        }
        return found
    }
}

val checkNoSourceComments = tasks.register<CheckNoSourceComments>("checkNoSourceComments") {
    group = "verification"
    description = "Fails when Kotlin, Kotlin script, Java, or AIDL sources contain comments."
    rootDirectory.set(layout.projectDirectory)
    sources.from(
        fileTree(layout.projectDirectory) {
            include("app/**", "logic/**", "extension-api/**", "gradle/**", "*.kts")
            exclude("**/build/**")
        }.filter { file -> file.extension in setOf("kt", "kts", "java", "aidl") },
    )
}

abstract class CheckMaxFileLines : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val testSources: ConfigurableFileCollection

    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    @TaskAction
    fun check() {
        val testLines = testSources.files.sumOf { it.readLines().size }
        if (testLines > MAXIMUM_TEST_KOTLIN_LINES) {
            throw GradleException(
                "Test Kotlin totals $testLines lines (budget $MAXIMUM_TEST_KOTLIN_LINES). " +
                    "Replace or shrink a test instead of adding one. See docs/TESTING.md#test-case-policy.",
            )
        }
        val root = rootDirectory.get().asFile
        val violations = sources.files.sortedBy { it.path }.mapNotNull { file ->
            val lines = file.readLines().size
            if (lines > MAXIMUM_PRODUCTION_KOTLIN_LINES) {
                "${file.relativeTo(root).invariantSeparatorsPath}:$lines lines (limit $MAXIMUM_PRODUCTION_KOTLIN_LINES)"
            } else {
                null
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException(
                "Production Kotlin files exceed $MAXIMUM_PRODUCTION_KOTLIN_LINES lines:\n" +
                    violations.joinToString("\n"),
            )
        }
    }

    private companion object {
        const val MAXIMUM_PRODUCTION_KOTLIN_LINES = 600
        const val MAXIMUM_TEST_KOTLIN_LINES = 1_000
    }
}

val checkMaxFileLines = tasks.register<CheckMaxFileLines>("checkMaxFileLines") {
    group = "verification"
    description = "Fails when a production Kotlin file exceeds 600 lines or all test Kotlin exceeds 1,000 lines."
    rootDirectory.set(layout.projectDirectory)
    testSources.from(
        fileTree(layout.projectDirectory) {
            include("app/src/test/**", "logic/src/test/**", "extension-api/src/test/**")
        }.filter { file -> file.extension == "kt" },
    )
    sources.from(
        fileTree(layout.projectDirectory) {
            include("app/src/main/**", "logic/src/main/**", "extension-api/src/main/**")
            exclude("**/build/**")
        }.filter { file -> file.extension == "kt" },
    )
}

abstract class CheckRepoRules : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sources: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val buildScripts: ConfigurableFileCollection

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val markdown: ConfigurableFileCollection

    @get:Internal
    abstract val rootDirectory: DirectoryProperty

    private val dependencyDeclaration = Regex(
        "(implementation|api|compileOnly|runtimeOnly)\"?\\s*\\(",
        RegexOption.IGNORE_CASE,
    )
    private val forbiddenDependencies = listOf(
        "firebase", "crashlytics", "com.google.android.gms", "analytics", "sentry", "appcenter",
        "mixpanel", "amplitude", "bugsnag", "datadog", "newrelic", "flurry",
    )

    @TaskAction
    fun check() {
        val root = rootDirectory.get().asFile
        fun File.rel() = relativeTo(root).invariantSeparatorsPath
        val violations = mutableListOf<String>()

        sources.files.sortedBy { it.path }.forEach { file ->
            if (Regex(".*Utils?\\.(kt|java)").matches(file.name)) {
                violations += "${file.rel()}: generic Utils files are not allowed. Move each helper " +
                    "beside its only feature, or to ui/components when two features share it."
            }
            if ("fallbackToDestructiveMigration" in file.readText()) {
                violations += "${file.rel()}: destructive Room migration. Write a Migration and export " +
                    "the schema under logic/schemas instead."
            }
        }
        buildScripts.files.sortedBy { it.path }.forEach { file ->
            if (file.name == "lint-baseline.xml") {
                violations += "${file.rel()}: lint baselines are not allowed. Fix or explicitly " +
                    "disable each lint issue with a reason in the module lint block."
                return@forEach
            }
            val text = file.readText()
            if (file.extension == "kts" && Regex("\\bbaseline\\s*(=|\\()").containsMatchIn(text)) {
                violations += "${file.rel()}: lint baselines are not allowed. Fix the reported issues."
            }
            text.lineSequence().forEachIndexed { index, line ->
                val hit = forbiddenDependencies.firstOrNull { line.lowercase().contains(it) }
                if (hit != null && (file.extension == "toml" || dependencyDeclaration.containsMatchIn(line))) {
                    violations += "${file.rel()}:${index + 1}: '$hit' looks like an analytics or " +
                        "proprietary SDK. Adding one needs an explicit product and license review."
                }
            }
        }
        val link = Regex("\\]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)")
        val fence = Regex("(?ms)^\\s*```.*?^\\s*```")
        markdown.files.sortedBy { it.path }.forEach { file ->
            val text = file.readText().replace("\r\n", "\n")
            text.lines().forEachIndexed { index, line ->
                if ('—' in line) {
                    violations += "${file.rel()}:${index + 1}: em dash. Use a comma, colon, " +
                        "parentheses, or two sentences."
                }
            }
            val prose = fence.replace(text) { match -> "\n".repeat(match.value.count { it == '\n' }) }
            prose.lines().forEachIndexed { index, line ->
                link.findAll(line).forEach { match ->
                    val target = match.groupValues[1].substringBefore('#')
                    val external = Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE)
                    if (target.isNotEmpty() && !external.containsMatchIn(target) &&
                        !file.parentFile.resolve(target).exists()
                    ) {
                        violations += "${file.rel()}:${index + 1}: broken relative link '$target'. " +
                            "Point it at an existing file or remove it."
                    }
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw GradleException("Repository rules failed:\n" + violations.joinToString("\n"))
        }
    }
}

val checkRepoRules = tasks.register<CheckRepoRules>("checkRepoRules") {
    group = "verification"
    description = "Fails on Utils files, destructive migrations, lint baselines, analytics SDKs, " +
        "em dashes, and broken relative Markdown links."
    rootDirectory.set(layout.projectDirectory)
    sources.from(
        fileTree(layout.projectDirectory) {
            include("app/src/**", "logic/src/**", "extension-api/src/**")
        }.filter { file -> file.extension in setOf("kt", "java") },
    )
    buildScripts.from(
        fileTree(layout.projectDirectory) {
            include("*.kts", "*/build.gradle.kts", "gradle/libs.versions.toml", "*/lint-baseline.xml")
        },
    )
    markdown.from(
        fileTree(layout.projectDirectory) {
            include("**/*.md")
            exclude("external/**", "**/build/**", "**/.gradle/**", "**/node_modules/**")
        },
    )
}

tasks.register("hostLint") {
    group = "verification"
    description = "Runs the source-comment, file line-limit, and repository rule checks and the debug lint gate for every production module."
    dependsOn(
        checkNoSourceComments,
        checkMaxFileLines,
        checkRepoRules,
        ":extension-api:lintDebug",
        ":logic:lintDebug",
        ":app:lintDebug",
    )
}


tasks.register("coverageReport") {
    group = "verification"
    description = "Runs deterministic JVM tests and generates debug coverage for every production module."
    dependsOn(
        ":extension-api:jacocoDebugUnitTestReport",
        ":logic:jacocoDebugUnitTestReport",
        ":app:jacocoDebugUnitTestReport",
    )
}
