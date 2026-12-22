package com.example

import com.example.data.DailyPlanItem
import com.example.data.PlannerDateUtils
import com.example.data.TimelineSlot
import com.example.data.TimetableEntry
import com.example.planner.EveningPlanScheduler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ExampleUnitTest {

    @Test
    fun computeOpenGaps_respectsTimetableAndPlannedBlocks() {
        val timetable = listOf(
            TimetableEntry(id = "t1", title = "Algorithms", dayOfWeek = 1, startMinutes = 9 * 60, endMinutes = 11 * 60),
            TimetableEntry(id = "t2", title = "Lab", dayOfWeek = 1, startMinutes = 14 * 60, endMinutes = 16 * 60)
        )
        val planned = listOf(
            DailyPlanItem(id = "p1", title = "Lunch & Walk", startMinutes = 12 * 60, endMinutes = 13 * 60)
        )

        val gaps = PlannerDateUtils.computeOpenGaps(timetable, planned)
        // Expected open windows >= 30m within 07:00..22:00:
        // 07:00-09:00 (120m), 11:00-12:00 (60m), 13:00-14:00 (60m), 16:00-22:00 (360m)
        assertEquals(4, gaps.size)
        assertEquals(7 * 60 to 9 * 60, gaps[0].startMinutes to gaps[0].endMinutes)
        assertEquals(11 * 60 to 12 * 60, gaps[1].startMinutes to gaps[1].endMinutes)
        assertEquals(13 * 60 to 14 * 60, gaps[2].startMinutes to gaps[2].endMinutes)
        assertEquals(16 * 60 to 22 * 60, gaps[3].startMinutes to gaps[3].endMinutes)
    }

    @Test
    fun buildUnifiedTimeline_flagsOverlappingPlanBlocks() {
        val timetable = listOf(
            TimetableEntry(id = "t1", title = "Morning Lecture", dayOfWeek = 2, startMinutes = 9 * 60, endMinutes = 10 * 60 + 30)
        )
        val planned = listOf(
            DailyPlanItem(id = "p_conflict", title = "Overlapping Call", startMinutes = 10 * 60, endMinutes = 11 * 60),
            DailyPlanItem(id = "p_clean", title = "Clean Block", startMinutes = 11 * 60, endMinutes = 12 * 60)
        )

        assertTrue(PlannerDateUtils.overlapsAnyTimetable(10 * 60, 11 * 60, timetable))
        assertFalse(PlannerDateUtils.overlapsAnyTimetable(11 * 60, 12 * 60, timetable))

        val slots = PlannerDateUtils.buildUnifiedTimeline(timetable, planned)
        val conflictSlot = slots.filterIsInstance<TimelineSlot.PlannedSlot>().first { it.item.id == "p_conflict" }
        val cleanSlot = slots.filterIsInstance<TimelineSlot.PlannedSlot>().first { it.item.id == "p_clean" }
        assertTrue(conflictSlot.overlapsTimetable)
        assertFalse(cleanSlot.overlapsTimetable)
    }

    @Test
    fun computeNextTriggerMillis_rollsToTomorrowWhenTimePassed() {
        val baseCal = Calendar.getInstance().apply {
            set(2026, Calendar.MAY, 10, 20, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMillis = baseCal.timeInMillis

        // 8:00 PM (1200 mins) already passed at 8:30 PM -> must schedule for May 11
        val nextPast = EveningPlanScheduler.computeNextTriggerMillis(20 * 60, nowMillis)
        val pastCal = Calendar.getInstance().apply { timeInMillis = nextPast }
        assertEquals(11, pastCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(20, pastCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, pastCal.get(Calendar.MINUTE))

        // 9:00 PM (1260 mins) is still ahead at 8:30 PM -> schedules for today May 10
        val nextFuture = EveningPlanScheduler.computeNextTriggerMillis(21 * 60, nowMillis)
        val futureCal = Calendar.getInstance().apply { timeInMillis = nextFuture }
        assertEquals(10, futureCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(21, futureCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, futureCal.get(Calendar.MINUTE))
    }
}
