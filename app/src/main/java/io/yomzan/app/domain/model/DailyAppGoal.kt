package io.yomzan.app.domain.model

object DailyAppGoal {
    const val MAX = 24 * 60
    private const val MINUTE_MS = 60_000L
    val presets = listOf(15, 30, 60)
    fun valid(input: String) = input.isEmpty() || input.toIntOrNull()?.let { it in 1..MAX } == true
    fun validDraft(input: String?) = input == null || (input.isNotEmpty() && valid(input))
    fun remaining(minutes: Int, used: Long): Long = minutes * MINUTE_MS - used
}
