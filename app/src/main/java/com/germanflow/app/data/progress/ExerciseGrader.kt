package com.germanflow.app.data.progress

import com.germanflow.app.data.content.models.ExerciseBlock

/**
 * The answer state for one [ExerciseBlock], kept per block id.
 *
 * A section's exercises are heterogeneous (multiple choice, fill blank,
 * match, reorder), so a flat `IntArray` no longer describes them — each
 * variant records what that variant actually collects.
 */
sealed interface ExerciseAnswer {
    /** MULTIPLE_CHOICE — index into [ExerciseBlock.options]; −1 = unanswered. */
    data class Choice(val index: Int = -1) : ExerciseAnswer

    /** FILL_BLANK — one raw string per [ExerciseBlock.items] entry. */
    data class Typed(val values: List<String> = emptyList()) : ExerciseAnswer

    /** MATCH — for each German term (index), the chosen English term index. */
    data class Matching(val assigned: List<Int> = emptyList()) : ExerciseAnswer

    /** REORDER — the builder reported a correctly arranged sentence. */
    data object Solved : ExerciseAnswer

    /** REORDER gave up via "Show answer" — attempted, but worth no points. */
    data object Skipped : ExerciseAnswer
}

/**
 * Points-per-exercise scoring (schema v2).
 *
 * Each [ExerciseBlock] declares how many points it is worth. Where a block
 * contains several items the points are shared evenly, so a ten-item match
 * weighs more than a single check. Section and exam percentages are both
 * `earned * 100 / totalPoints`.
 */
object ExerciseGrader {

    fun total(block: ExerciseBlock): Int = block.points.coerceAtLeast(0)

    /** Points earned, 0 when unanswered or answered incorrectly. */
    fun earned(block: ExerciseBlock, answer: ExerciseAnswer?): Int {
        val points = total(block)
        if (points == 0) return 0

        return when (block.variant) {
            MULTIPLE_CHOICE -> {
                val chosen = (answer as? ExerciseAnswer.Choice)?.index ?: return 0
                if (chosen >= 0 && chosen == block.correctIndex) points else 0
            }

            FILL_BLANK -> {
                val typed = (answer as? ExerciseAnswer.Typed) ?: return 0
                val items = block.items
                if (items.isEmpty()) return 0
                val correct = items.indices.count { i ->
                    typed.values.getOrNull(i).isAccepted(items[i].answers)
                }
                points * correct / items.size
            }

            MATCH -> {
                val matching = (answer as? ExerciseAnswer.Matching) ?: return 0
                val pairs = block.pairs
                if (pairs.isEmpty()) return 0
                val correct = pairs.indices.count { i -> matching.assigned.getOrNull(i) == i }
                points * correct / pairs.size
            }

            REORDER -> if (answer is ExerciseAnswer.Solved) points else 0

            else -> 0
        }
    }

    /** Whether the learner has committed an attempt worth revealing. */
    fun isAnswered(block: ExerciseBlock, answer: ExerciseAnswer?): Boolean = when (block.variant) {
        MULTIPLE_CHOICE -> (answer as? ExerciseAnswer.Choice)?.index?.let { it >= 0 } ?: false
        FILL_BLANK -> (answer as? ExerciseAnswer.Typed)
            ?.values?.any { it.isNotBlank() } ?: false
        MATCH -> (answer as? ExerciseAnswer.Matching)
            ?.assigned?.any { it >= 0 } ?: false
        REORDER -> answer is ExerciseAnswer.Solved
        else -> false
    }

    /** Earned/total across several blocks, as a percentage. Unanswered = lost. */
    fun percent(earned: Int, total: Int): Int =
        if (total <= 0) 0 else (earned * 100 / total).coerceIn(0, 100)

    private val MULTIPLE_CHOICE = "MULTIPLE_CHOICE"
    private val FILL_BLANK = "FILL_BLANK"
    private val MATCH = "MATCH"
    private val REORDER = "REORDER"

    private fun String?.isAccepted(answers: List<String>): Boolean {
        if (this.isNullOrBlank()) return false
        val guess = trim().lowercase()
        return answers.any { it.trim().lowercase() == guess }
    }
}
