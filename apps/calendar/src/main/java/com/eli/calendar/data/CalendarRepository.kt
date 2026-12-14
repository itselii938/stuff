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
                            isFromSystemCalendar = false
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

    fun loadSystemEvents(windowDays: Long = 60L): List<CalendarEventItem> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return emptyList()
        }
        val now = System.currentTimeMillis()
        val minMs = now - 7L * 86_400_000L
        val maxMs = now + windowDays * 86_400_000L
        val list = mutableListOf<CalendarEventItem>()
        runCatching {
            val projection = arrayOf(
                CalendarContract.Events._ID,
                CalendarContract.Events.TITLE,
                CalendarContract.Events.DESCRIPTION,
                CalendarContract.Events.DTSTART,
                CalendarContract.Events.DTEND
            )
            val sel = "${CalendarContract.Events.DTSTART} >= ? AND ${CalendarContract.Events.DTSTART} <= ? AND ${CalendarContract.Events.DELETED} = 0"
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
                while (c.moveToNext()) {
                    val start = c.getLong(startIdx)
                    val end = c.getLong(endIdx).let { if (it > start) it else start + 3_600_000L }
                    list.add(
                        CalendarEventItem(
                            id = "sys_${c.getLong(idIdx)}",
                            title = c.getString(titleIdx)?.takeIf { it.isNotBlank() } ?: "(No title)",
                            notes = c.getString(descIdx).orEmpty(),
                            startMillis = start,
                            endMillis = end,
                            remindMinutesBefore = 0,
                            isFromSystemCalendar = true
                        )
                    )
                }
            }
        }
        return list
    }

    fun loadAllEvents(): List<CalendarEventItem> {
        val merged = (loadLocalEvents() + loadSystemEvents()).sortedBy { it.startMillis }
        syncNextEventCard(merged)
        return merged
    }

    fun scheduleReminder(event: CalendarEventItem) {
        if (event.remindMinutesBefore < 0) return
        val triggerAt = event.startMillis - event.remindMinutesBefore * 60_000L
        if (triggerAt <= System.currentTimeMillis()) return
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = reminderPendingIntent(event)
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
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
                CalendarLogic.formatEventTimeRange(event.startMillis, event.endMillis)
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
                CalendarLogic.formatEventTimeRange(next.startMillis, next.endMillis)
            )
        } else {
            StuffLiveCardStore.updateNextEvent(context, null, null)
        }
    }
}
