package dev.paperreader.app.ui.model

import androidx.annotation.StringRes
import dev.paperreader.app.R

enum class ResearchField(@StringRes val label: Int, val hue: Float) {
    LANGUAGE(R.string.field_language, 30f),
    ECONOMICS(R.string.field_economics, 65f),
    LIFE_SCIENCES(R.string.field_life_sciences, 110f),
    LEARNING(R.string.field_learning, 150f),
    ROBOTICS(R.string.field_robotics, 190f),
    PHYSICS(R.string.field_physics, 215f),
    VISION(R.string.field_vision, 245f),
    MATHEMATICS(R.string.field_mathematics, 275f),
    STATISTICS(R.string.field_statistics, 300f),
    COMPUTING(R.string.field_computing, 340f),
}

fun researchFieldOf(subjects: List<String>): ResearchField? = subjects.firstNotNullOfOrNull(::researchFieldOfSubject)

private fun researchFieldOfSubject(subject: String): ResearchField? {
    val value = subject.trim().lowercase()
    if (value.isEmpty()) return null
    ARXIV_CATEGORY_FIELDS[value]?.let { return it }
    val archive = value.substringBefore('.')
    ARXIV_ARCHIVE_FIELDS[archive]?.let { return it }
    if (PHYSICS_ARCHIVES.any { archive == it || archive.startsWith("$it-") }) return ResearchField.PHYSICS
    return SUBJECT_NAME_FIELDS[value]
}

private val ARXIV_CATEGORY_FIELDS = mapOf(
    "cs.cl" to ResearchField.LANGUAGE,
    "cs.lg" to ResearchField.LEARNING,
    "cs.ai" to ResearchField.LEARNING,
    "cs.ne" to ResearchField.LEARNING,
    "stat.ml" to ResearchField.LEARNING,
    "cs.cv" to ResearchField.VISION,
    "eess.iv" to ResearchField.VISION,
    "cs.ro" to ResearchField.ROBOTICS,
    "cs.sy" to ResearchField.ROBOTICS,
    "eess.sy" to ResearchField.ROBOTICS,
)

private val ARXIV_ARCHIVE_FIELDS = mapOf(
    "cs" to ResearchField.COMPUTING,
    "stat" to ResearchField.STATISTICS,
    "math" to ResearchField.MATHEMATICS,
    "q-bio" to ResearchField.LIFE_SCIENCES,
    "econ" to ResearchField.ECONOMICS,
    "q-fin" to ResearchField.ECONOMICS,
)

private val PHYSICS_ARCHIVES = listOf(
    "physics", "astro-ph", "cond-mat", "hep", "gr-qc", "quant-ph", "nucl", "nlin", "math-ph",
)

private val SUBJECT_NAME_FIELDS = mapOf(
    "computation and language" to ResearchField.LANGUAGE,
    "linguistics" to ResearchField.LANGUAGE,
    "machine learning" to ResearchField.LEARNING,
    "artificial intelligence" to ResearchField.LEARNING,
    "computer vision and pattern recognition" to ResearchField.VISION,
    "robotics" to ResearchField.ROBOTICS,
    "computer science" to ResearchField.COMPUTING,
    "mathematics" to ResearchField.MATHEMATICS,
    "statistics" to ResearchField.STATISTICS,
    "physics" to ResearchField.PHYSICS,
    "biology" to ResearchField.LIFE_SCIENCES,
    "medicine" to ResearchField.LIFE_SCIENCES,
    "economics" to ResearchField.ECONOMICS,
)
