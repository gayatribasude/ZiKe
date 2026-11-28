package com.zike.app.ui

import com.zike.app.core.srs.Phase
import java.time.Duration
import java.time.Instant

/**
 * Human wording for a due date. Cards created by import are due immediately;
 * after a review the date is in the future, which is why Home can legitimately
 * say "0 due" while words still exist.
 */
fun dueLabel(dueAt: Instant?, now: Instant): String = when {
    dueAt == null -> "new"
    !dueAt.isAfter(now) -> "due now"
    else -> {
        val minutes = Duration.between(now, dueAt).toMinutes()
        when {
            minutes < 60 -> "in ${minutes.coerceAtLeast(1)} min"
            minutes < 24 * 60 -> "in ${minutes / 60} h"
            else -> "in ${minutes / (24 * 60)} d"
        }
    }
}

fun skillName(skill: String): String = when (skill) {
    "read" -> "Read"
    "listen" -> "Listen"
    "produce" -> "Type pinyin"
    "handwrite" -> "Write"
    "speak" -> "Speak"
    else -> skill.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
}

fun phaseName(phase: Phase): String = phase.name.lowercase()
