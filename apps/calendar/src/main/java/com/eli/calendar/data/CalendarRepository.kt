package com.eli.calendar.data

import android.Manifest
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import com.eli.calendar.domain.CalendarEventItem
import com.eli.calendar.domain.CalendarLogic
import com.yilai.stuff.core.StuffLiveCardStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset

class CalendarRepository(private val context: Context) {

    private val file = File(context.applicationContext.filesDir, "calendar_events.json")

    @Synchronized
    fun loadLocalEvents(): List<CalendarEventItem> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    add(
                        CalendarEventItem(
                            id = o.getString("id"),
                            title = o.getString("title"),
                            notes = o.optString("notes", ""),
                            startMillis = o.getLong("startMillis"),
                            endMillis = o.getLong("endMillis"),
                            remindMinutesBefore = o.optInt("remindMinutesBefore", 15),
                            isFromSystemCalendar = false,
                            isAllDay = o.optBoolean("isAllDay", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    @Synchronized
    fun saveLocalEvents(events: List<CalendarEventItem>) {
        val localOnly = events.filterNot { it.isFromSystemCalendar }
        runCatching {
            file.parentFile?.mkdirs()
            val arr = JSONArray().apply {
                localOnly.forEach { ev ->
                    put(
                        JSONObject().apply {
                            put("id", ev.id)
                            put("title", ev.title)
                            put("notes", ev.notes)
                            put("startMillis", ev.startMillis)
                            put("endMillis", ev.endMillis)
                            put("remindMinutesBefore", ev.remindMinutesBefore)
                            put("isAllDay", ev.isAllDay)
                        }
                    )
                }
            }
            val tmp = File(file.parentFile, "calendar_events.json.tmp")
            tmp.writeText(arr.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(arr.toString())
                tmp.delete()
            }
        }
        syncNextEventCard(events)
    }

    fun loadSystemEvents(
        month: YearMonth? = null,
        windowDays: Long = 60L
    ): List<CalendarEventItem> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val minMs: Long
        val maxMs: Long
        if (month != null) {
            minMs = month.atDay(1).minusDays(7).atStartOfDay(zone).toInstant().toEpochMilli()
            maxMs = month.atEndOfMonth().plusDays(8).atStartOfDay(zone).toInstant().toEpochMilli()
        } else {
            minMs = now - 7L * 86_400_000L
            maxMs = now + windowDays * 86_400_000L
        }
        val list = mutableListOf<CalendarEventItem>()
        runCatching {
            val projection = arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DESCRIPTION,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND,
                CalendarContract.Events.ALL_DAY
            )
            val sel = "${CalendarContract.Events.DTEND} >= ? AND ${CalendarContract.Events.DTSTART} <= ? AND ${CalendarContract.Events.DELETED} = 0"
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                sel,
                arrayOf(minMs.toString(), maxMs.toString()),
                "${CalendarContract.Events.DTSTART} ASC"
            )?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(CalendarContract.Events._ID)
                val titleIdx = c.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                val descIdx = c.getColumnIndexOrThrow(CalendarContract.Events.DESCRIPTION)
                val startIdx = c.getColumnIndexOrThrow(CalendarContract.Events.DTSTART)
                val endIdx = c.getColumnIndexOrThrow(CalendarContract.Events.DTEND)
                val allDayIdx = c.getColumnIndex(CalendarContract.Events.ALL_DAY)
                while (c.moveToNext()) {
                    val start = c.getLong(startIdx)
                    val end = c.getLong(endIdx).let { if (it > start) it else start + 3_600_000L }
                    val allDay = allDayIdx >= 0 && c.getInt(allDayIdx) == 1
                    list.add(
                        CalendarEventItem(
                            id = "sys_${c.getLong(idIdx)}",
                            title = c.getString(titleIdx)?.takeIf { it.isNotBlank() } ?: "(No title)",
                            notes = c.getString(descIdx).orEmpty(),
                            startMillis = start,
                            endMillis = end,
                            remindMinutesBefore = -1,
                            isFromSystemCalendar = true,
                            isAllDay = allDay
                        )
                    )
                }
            }
        }
        return list
    }

    fun loadAllEvents(month: YearMonth? = null): List<CalendarEventItem> {
        val merged = (loadLocalEvents() + loadSystemEvents(month = month)).sortedBy { it.startMillis }
        syncNextEventCard(merged)
        return merged
    }

    fun scheduleReminder(event: CalendarEventItem) {
        val triggerAt = CalendarLogic.reminderTriggerMillis(event) ?: return
        if (triggerAt <= System.currentTimeMillis()) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = reminderPendingIntent(event)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
        }
    }

    fun rescheduleUpcomingReminders(nowMillis: Long = System.currentTimeMillis()) {
        loadLocalEvents().forEach { ev ->
            val triggerAt = CalendarLogic.reminderTriggerMillis(ev) ?: return@forEach
            if (triggerAt > nowMillis) {
                scheduleReminder(ev)
            }
        }
    }

    fun cancelReminder(event: CalendarEventItem) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        runCatching { am.cancel(reminderPendingIntent(event)) }
    }

    private fun reminderPendingIntent(event: CalendarEventItem): PendingIntent {
        val intent = Intent(context, CalendarReminderReceiver::class.java).apply {
            putExtra(CalendarReminderReceiver.EXTRA_EVENT_ID, event.id)
            putExtra(CalendarReminderReceiver.EXTRA_TITLE, event.title)
            putExtra(
                CalendarReminderReceiver.EXTRA_TIME,
                CalendarLogic.formatEventSchedule(event)
            )
        }
        return PendingIntent.getBroadcast(
            context,
            event.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun syncNextEventCard(events: List<CalendarEventItem>) {
        val next = CalendarLogic.nextUpcomingEvent(events)
        if (next != null) {
            StuffLiveCardStore.updateNextEvent(
                context,
                next.title,
                CalendarLogic.formatEventSchedule(next)
            )
        } else {
            StuffLiveCardStore.updateNextEvent(context, null, null)
        }
    }
}
