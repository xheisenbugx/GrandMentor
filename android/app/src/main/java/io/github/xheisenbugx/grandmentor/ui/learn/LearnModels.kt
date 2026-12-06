package io.github.xheisenbugx.grandmentor.ui.learn

import androidx.compose.runtime.Immutable
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Wire shapes of the learn-group endpoints (docs/CONTRACT.md §4, "Interactive lessons",
// "Quick drills", "Classic games", "Guided first week"). Unknown fields are ignored; every field
// has a default so partial or older payloads still decode.

// ---------------------------------------------------------------------------------- courses

@Immutable
@Serializable
data class StepArrow(val from: String = "", val to: String = "", val color: String = "green")

@Immutable
@Serializable
data class ChoiceOption(
    val text: String = "",
    val arrows: List<StepArrow> = emptyList(),
    val correct: Boolean = false,
    val explain: String = "",
)

/** A step task as sent by the server (`Task` + flattened `TaskExtra`). See [normalizeTask]. */
@Immutable
@Serializable
data class RawTask(
    val kind: String = "",
    val prompt: String = "",
    val solution: List<String> = emptyList(),
    val hint: String? = null,
    val success: String = "",
    val game: String? = null,
    val notes: List<String?> = emptyList(),
    val answer: Int? = null,
    val choices: List<Int> = emptyList(),
    val squares: List<String> = emptyList(),
    val blind: Boolean = false,
    val options: List<ChoiceOption> = emptyList(),
)

@Immutable
@Serializable
data class LessonStep(
    val text: String = "",
    val fen: String? = null,
    val orientation: String? = null,
    val arrows: List<StepArrow> = emptyList(),
    val highlights: List<String> = emptyList(),
    val task: RawTask? = null,
)

@Immutable
@Serializable
data class Lesson(
    val id: String = "",
    val title: String = "",
    val summary: String = "",
    val steps: List<LessonStep> = emptyList(),
)

@Immutable
@Serializable
data class Course(
    val id: String = "",
    val title: String = "",
    val category: String = "",
    val level: String = "",
    val description: String = "",
    val icon: String = "",
    @SerialName("lesson_count") val lessonCount: Int = 0,
    val lessons: List<Lesson> = emptyList(),
)

@Immutable
@Serializable
data class LessonProgress(
    @SerialName("course_id") val courseId: String = "",
    @SerialName("lesson_id") val lessonId: String = "",
    val completed: Boolean = false,
    @SerialName("updated_at") val updatedAt: String = "",
)

@Serializable
data class ProgressBody(
    @SerialName("course_id") val courseId: String,
    @SerialName("lesson_id") val lessonId: String,
    val completed: Boolean,
)

@Serializable
data class AnalyzeBody(
    val fen: String,
    @SerialName("movetime_ms") val movetimeMs: Int,
    val depth: Int,
)

// ---------------------------------------------------------------------------------- drills

@Immutable
@Serializable
data class DrillVariantStats(
    val id: String = "",
    val best: Int? = null,
    val plays: Int = 0,
    val recent: List<Int> = emptyList(),
)

@Immutable
@Serializable
data class DrillStats(val id: String = "", val variants: List<DrillVariantStats> = emptyList())

@Serializable
data class DrillsResponse(val drills: List<DrillStats> = emptyList())

@Immutable
@Serializable
data class HangingPiece(val square: String = "", val piece: String = "")

@Immutable
@Serializable
data class CheckAnswer(val uci: String = "", val san: String = "")

/** One batch item; which fields are set depends on the drill. */
@Immutable
@Serializable
data class DrillItem(
    val fen: String = "",
    val hanging: List<HangingPiece> = emptyList(),
    val white: Int = 0,
    val black: Int = 0,
    val diff: Int = 0,
    val options: List<Int> = emptyList(),
    val answers: List<CheckAnswer> = emptyList(),
    val start: String = "",
    val target: String = "",
    @SerialName("min_moves") val minMoves: Int = 0,
    val blocked: List<String> = emptyList(),
    val path: List<String> = emptyList(),
)

@Serializable
data class DrillBatch(val items: List<DrillItem> = emptyList())

@Serializable
data class DrillScoreBody(
    val variant: String,
    val score: Int,
    val correct: Int,
    val total: Int,
    @SerialName("duration_ms") val durationMs: Long,
)

@Serializable
data class DrillScoreResult(
    val score: Int = 0,
    val best: Int? = null,
    @SerialName("previous_best") val previousBest: Int? = null,
    @SerialName("is_best") val isBest: Boolean = false,
    val plays: Int = 0,
)

// ---------------------------------------------------------------------------------- classics

@Immutable
@Serializable
data class ClassicAnswer(val ply: Int = 0, val correct: Boolean = false)

@Immutable
@Serializable
data class ClassicProgress(
    @SerialName("last_ply") val lastPly: Int = 0,
    @SerialName("max_ply") val maxPly: Int = 0,
    val completed: Boolean = false,
    val answers: List<ClassicAnswer> = emptyList(),
)

@Immutable
@Serializable
data class ClassicAnnotation(
    val ply: Int = 0,
    val text: String = "",
    val label: String? = null,
    val arrows: List<StepArrow> = emptyList(),
    val highlights: List<String> = emptyList(),
)

@Immutable
@Serializable
data class ClassicQuestion(
    val ply: Int = 0,
    val prompt: String = "",
    val hint: String? = null,
    val explanation: String = "",
    @SerialName("answer_uci") val answerUci: String = "",
    @SerialName("answer_san") val answerSan: String = "",
    val accept: List<String> = emptyList(),
)

/** `ClassicSummary` (list) and the full `Classic` (detail) share one shape here. */
@Immutable
@Serializable
data class Classic(
    val id: String = "",
    val title: String = "",
    val white: String = "",
    val black: String = "",
    val event: String = "",
    val year: Int = 0,
    val result: String = "",
    val opening: String = "",
    val level: String = "",
    val themes: List<String> = emptyList(),
    val era: String = "",
    val orientation: String = "white",
    val summary: String = "",
    @SerialName("key_fen") val keyFen: String = "",
    val plies: Int = 0,
    @SerialName("question_count") val questionCount: Int = 0,
    val uci: List<String> = emptyList(),
    val annotations: List<ClassicAnnotation> = emptyList(),
    val questions: List<ClassicQuestion> = emptyList(),
    val progress: ClassicProgress? = null,
)

@Serializable
data class ClassicPlyBody(val ply: Int, val completed: Boolean? = null)

@Serializable
data class ClassicAnswerBody(val answer: ClassicAnswer)

// ---------------------------------------------------------------------------------- first week

@Immutable
@Serializable
data class FirstWeekStepProgress(val have: Int = 0, val need: Int = 0)

@Immutable
@Serializable
data class FirstWeekStep(
    val id: String = "",
    val kind: String = "",
    val href: String = "",
    val done: Boolean = false,
    val manual: Boolean = false,
    val progress: FirstWeekStepProgress? = null,
)

@Immutable
@Serializable
data class FirstWeekDay(
    val day: Int = 0,
    val id: String = "",
    val emoji: String = "",
    @SerialName("unlock_on") val unlockOn: String = "",
    val unlocked: Boolean = false,
    val done: Boolean = false,
    val steps: List<FirstWeekStep> = emptyList(),
)

@Immutable
@Serializable
data class FirstWeekState(
    val started: Boolean = false,
    @SerialName("started_on") val startedOn: String? = null,
    val today: String = "",
    val dismissed: Boolean = false,
    val eligible: Boolean = false,
    @SerialName("unlocked_days") val unlockedDays: Int = 0,
    @SerialName("completed_days") val completedDays: Int = 0,
    @SerialName("week_complete") val weekComplete: Boolean = false,
    @SerialName("current_day") val currentDay: Int? = null,
    val days: List<FirstWeekDay> = emptyList(),
    @SerialName("newly_done") val newlyDone: List<String> = emptyList(),
    @SerialName("newly_completed_days") val newlyCompletedDays: List<Int> = emptyList(),
    @SerialName("week_just_completed") val weekJustCompleted: Boolean = false,
)

@Serializable
data class FirstWeekStepBody(@SerialName("step_id") val stepId: String, val done: Boolean)

@Serializable
data class FirstWeekDismissBody(val dismissed: Boolean)

@Serializable
class EmptyBody
