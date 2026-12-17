package com.glass.widgets.feature.transport

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

data class Departure(
    val line: String,
    val routeType: Int,
    val color: String?,
    val textColor: String?,
    val headsign: String,
    val stopId: String,
    val stopName: String,
    val tripId: String,
    val stopSequence: Int,
    val serviceDate: Int,
    val scheduledMillis: Long,
    val millis: Long = scheduledMillis,
    val realtime: Boolean = false,
    val delaySeconds: Int? = null,
) {
    val isTram: Boolean get() = routeType == 0 || routeType == 5 || routeType == 12
}

/** Calcul des prochains passages THÉORIQUES à partir des données GTFS (service du jour, horaires après minuit). */
object DepartureCalculator {
    fun dateInt(d: LocalDate) = d.year * 10000 + d.monthValue * 100 + d.dayOfMonth

    /** Services actifs à la date donnée : calendar.txt (jour + période) corrigé par calendar_dates.txt (1 ajout, 2 suppression). */
    fun activeServices(date: LocalDate, calendars: List<GtfsCalendar>, dates: List<GtfsCalendarDate>): Set<String> {
        val d = dateInt(date)
        val dow = date.dayOfWeek.value - 1
        val set = calendars.filter { d in it.startDate..it.endDate && it.runsOn(dow) }.map { it.serviceId }.toMutableSet()
        dates.filter { it.date == d }.forEach { if (it.exceptionType == 1) set += it.serviceId else if (it.exceptionType == 2) set -= it.serviceId }
        return set
    }

    /** Origine d'un jour de service GTFS : « midi moins 12 h » (correct les jours de changement d'heure). */
    fun serviceDayStart(date: LocalDate, zone: ZoneId): ZonedDateTime = ZonedDateTime.of(date, LocalTime.NOON, zone).minusHours(12)

    fun next(
        nowMillis: Long,
        zone: ZoneId,
        stopTimes: List<GtfsStopTime>,
        trips: Map<String, GtfsTrip>,
        routes: Map<String, GtfsRoute>,
        stopNames: Map<String, String>,
        calendars: List<GtfsCalendar>,
        calendarDates: List<GtfsCalendarDate>,
        limit: Int = 20,
        horizonMillis: Long = 12 * 3_600_000L,
        graceMillis: Long = 60_000L,
    ): List<Departure> {
        val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
        val out = ArrayList<Departure>()
        // Veille (passages 24:xx:xx encore à venir), aujourd'hui, demain (horizon de nuit)
        for (date in listOf(today.minusDays(1), today, today.plusDays(1))) {
            val services = activeServices(date, calendars, calendarDates)
            if (services.isEmpty()) continue
            val origin = serviceDayStart(date, zone).toInstant().toEpochMilli()
            for (st in stopTimes) {
                val trip = trips[st.tripId] ?: continue
                if (trip.serviceId !in services) continue
                val t = origin + st.departureSecs * 1000L
                if (t < nowMillis - graceMillis || t > nowMillis + horizonMillis) continue
                val route = routes[trip.routeId]
                out += Departure(
                    line = route?.shortName ?: route?.longName ?: trip.routeId,
                    routeType = route?.type ?: 3,
                    color = route?.color, textColor = route?.textColor,
                    headsign = trip.headsign ?: route?.longName ?: "",
                    stopId = st.stopId, stopName = stopNames[st.stopId] ?: st.stopId,
                    tripId = trip.tripId, stopSequence = st.stopSequence, serviceDate = dateInt(date),
                    scheduledMillis = t,
                )
            }
        }
        return out.sortedBy { it.millis }.take(limit)
    }
}

/** Fusion des mises à jour temps réel GTFS-RT (TripUpdates) avec les passages théoriques. */
object RealtimeMerger {
    fun apply(departures: List<Departure>, updates: List<RtTripUpdate>, nowMillis: Long): List<Departure> {
        if (updates.isEmpty()) return departures
        val byTrip = updates.filter { it.tripId != null }.groupBy { it.tripId!! }
        return departures.mapNotNull { d ->
            val u = byTrip[d.tripId]?.firstOrNull { it.startDate == null || it.startDate == d.serviceDate.toString() } ?: return@mapNotNull d
            if (u.canceled) return@mapNotNull null
            val stu = u.stopTimeUpdates.firstOrNull { (it.stopSequence != null && it.stopSequence == d.stopSequence) || (it.stopId != null && it.stopId == d.stopId) }
            val newMillis: Long?
            val delay: Int?
            if (stu != null) {
                if (stu.skipped) return@mapNotNull null
                val abs = stu.departureTime ?: stu.arrivalTime
                delay = stu.departureDelay ?: stu.arrivalDelay
                newMillis = abs?.times(1000) ?: delay?.let { d.scheduledMillis + it * 1000L }
            } else {
                // propagation : dernier retard connu à un arrêt précédent, sinon retard global du trajet
                val prev = u.stopTimeUpdates.filter { it.stopSequence != null && it.stopSequence < d.stopSequence }.maxByOrNull { it.stopSequence!! }
                delay = prev?.let { it.departureDelay ?: it.arrivalDelay } ?: u.delay
                newMillis = delay?.let { d.scheduledMillis + it * 1000L }
            }
            if (newMillis == null) d
            else d.copy(millis = newMillis, realtime = true, delaySeconds = delay ?: ((newMillis - d.scheduledMillis) / 1000).toInt())
        }.filter { it.millis >= nowMillis - 60_000 }.sortedBy { it.millis }
    }
}
