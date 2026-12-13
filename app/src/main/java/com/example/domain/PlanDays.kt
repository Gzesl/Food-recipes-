package com.example.domain

import java.util.TimeZone

/** Day arithmetic for the weekly planner without java.time (the app still runs on Android 7). */
object PlanDays {

    private const val DAY_MS = 86_400_000L
    private val NAMES = listOf("الأحد", "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت")

    fun today(nowMillis: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): Long =
        Math.floorDiv(nowMillis + zone.getOffset(nowMillis), DAY_MS)

    /** 0 = Sunday … 6 = Saturday. 1970-01-01 was a Thursday. */
    fun dayOfWeek(epochDay: Long): Int = Math.floorMod(epochDay + 4, 7L).toInt()

    /** Weeks start on Saturday. */
    fun weekStart(epochDay: Long): Long = epochDay - Math.floorMod(epochDay + 5, 7L)

    fun dayName(epochDay: Long): String = NAMES[dayOfWeek(epochDay)]

    /** "12/3" (day/month). */
    fun shortDate(epochDay: Long): String {
        val cal = java.util.Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.timeInMillis = epochDay * DAY_MS
        return "${cal.get(java.util.Calendar.DAY_OF_MONTH)}/${cal.get(java.util.Calendar.MONTH) + 1}"
    }
}
