package com.glass.widgets.core.util

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat

data class CalendarInfo(val id: Long, val name: String, val account: String, val color: Int)
data class CalendarEvent(
    val eventId: Long,
    val calendarId: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val location: String?,
    val description: String?,
    val allDay: Boolean,
)

/** Lecture du calendrier Android (Samsung Calendar, Google Agenda…) — nécessite READ_CALENDAR. */
object CalendarReader {
    fun hasPermission(context: Context) =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(context: Context): List<CalendarInfo> {
        if (!hasPermission(context)) return emptyList()
        val out = mutableListOf<CalendarInfo>()
        runCatching {
            context.contentResolver.query(
                CalendarContract.Calendars.CONTENT_URI,
                arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
                    CalendarContract.Calendars.ACCOUNT_NAME, CalendarContract.Calendars.CALENDAR_COLOR),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) out += CalendarInfo(c.getLong(0), c.getString(1) ?: "Agenda", c.getString(2) ?: "", c.getInt(3))
            }
        }
        return out
    }

    /** Occurrences (récurrences développées) entre [from] et [to]. */
    fun events(context: Context, from: Long, to: Long, calendarIds: Set<Long>? = null): List<CalendarEvent> {
        if (!hasPermission(context)) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, from); ContentUris.appendId(it, to)
        }.build()
        val out = mutableListOf<CalendarEvent>()
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.CALENDAR_ID, CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.BEGIN, CalendarContract.Instances.END, CalendarContract.Instances.EVENT_LOCATION,
                    CalendarContract.Instances.DESCRIPTION, CalendarContract.Instances.ALL_DAY),
                null, null, CalendarContract.Instances.BEGIN + " ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val calId = c.getLong(1)
                    if (calendarIds != null && calId !in calendarIds) continue
                    out += CalendarEvent(c.getLong(0), calId, c.getString(2) ?: "(sans titre)", c.getLong(3), c.getLong(4),
                        c.getString(5), c.getString(6), c.getInt(7) == 1)
                }
            }
        }
        return out
    }
}
