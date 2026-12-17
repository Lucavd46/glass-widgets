package com.glass.widgets.feature.transport

/** Mise à jour de passage GTFS-RT (sous-ensemble utile de TripUpdate.StopTimeUpdate). */
data class RtStopTimeUpdate(
    val stopSequence: Int?,
    val stopId: String?,
    val arrivalDelay: Int?,
    val arrivalTime: Long?,
    val departureDelay: Int?,
    val departureTime: Long?,
    val skipped: Boolean,
)

data class RtTripUpdate(
    val entityId: String?,
    val tripId: String?,
    val routeId: String?,
    val startDate: String?,
    val canceled: Boolean,
    val delay: Int?,
    val timestamp: Long?,
    val stopTimeUpdates: List<RtStopTimeUpdate>,
)

data class RtFeed(val timestamp: Long?, val tripUpdates: List<RtTripUpdate>)

class ProtobufException(message: String) : Exception(message)

/** Lecteur protobuf minimal (varints, longueur délimitée, fixed32/64 ignorés). */
class ProtoReader(private val buf: ByteArray, private var pos: Int = 0, private val end: Int = buf.size) {
    fun hasMore() = pos < end

    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (shift < 64) {
            if (pos >= end) throw ProtobufException("varint tronqué")
            val b = buf[pos++].toInt()
            result = result or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) return result
            shift += 7
        }
        throw ProtobufException("varint trop long")
    }

    /** Retourne (numéro de champ, type de fil). */
    fun readTag(): Pair<Int, Int> { val t = readVarint(); return (t ushr 3).toInt() to (t and 7).toInt() }

    fun readBytes(): ByteArray {
        val len = readVarint().toInt()
        if (len < 0 || pos + len > end) throw ProtobufException("longueur invalide")
        return buf.copyOfRange(pos, pos + len).also { pos += len }
    }

    fun readString() = String(readBytes(), Charsets.UTF_8)
    fun sub(): ProtoReader { val b = readBytes(); return ProtoReader(b) }

    fun skip(wireType: Int) {
        when (wireType) {
            0 -> readVarint()
            1 -> pos += 8
            2 -> { val len = readVarint().toInt(); if (len < 0 || pos + len > end) throw ProtobufException("longueur invalide"); pos += len }
            5 -> pos += 4
            else -> throw ProtobufException("type de fil non pris en charge : $wireType")
        }
        if (pos > end) throw ProtobufException("message tronqué")
    }
}

/**
 * Décodeur GTFS-realtime (FeedMessage → TripUpdates) écrit à la main, sans dépendance protobuf.
 * Numéros de champs : https://gtfs.org/realtime/reference/
 */
object GtfsRtDecoder {
    fun decode(bytes: ByteArray): RtFeed {
        val r = ProtoReader(bytes)
        var ts: Long? = null
        val updates = mutableListOf<RtTripUpdate>()
        while (r.hasMore()) {
            val (f, w) = r.readTag()
            when {
                f == 1 && w == 2 -> ts = header(r.sub())
                f == 2 && w == 2 -> entity(r.sub())?.let { updates += it }
                else -> r.skip(w)
            }
        }
        return RtFeed(ts, updates)
    }

    private fun header(r: ProtoReader): Long? {
        var ts: Long? = null
        while (r.hasMore()) { val (f, w) = r.readTag(); if (f == 3 && w == 0) ts = r.readVarint() else r.skip(w) }
        return ts
    }

    private fun entity(r: ProtoReader): RtTripUpdate? {
        var id: String? = null
        var tu: RtTripUpdate? = null
        var deleted = false
        while (r.hasMore()) {
            val (f, w) = r.readTag()
            when {
                f == 1 && w == 2 -> id = r.readString()
                f == 2 && w == 0 -> deleted = r.readVarint() != 0L
                f == 3 && w == 2 -> tu = tripUpdate(r.sub())
                else -> r.skip(w)
            }
        }
        return if (deleted) null else tu?.copy(entityId = id)
    }

    private fun tripUpdate(r: ProtoReader): RtTripUpdate {
        var tripId: String? = null; var routeId: String? = null; var startDate: String? = null; var canceled = false
        var delay: Int? = null; var ts: Long? = null
        val stus = mutableListOf<RtStopTimeUpdate>()
        while (r.hasMore()) {
            val (f, w) = r.readTag()
            when {
                f == 1 && w == 2 -> {
                    val t = r.sub()
                    while (t.hasMore()) {
                        val (tf, tw) = t.readTag()
                        when {
                            tf == 1 && tw == 2 -> tripId = t.readString()
                            tf == 3 && tw == 2 -> startDate = t.readString()
                            tf == 4 && tw == 0 -> canceled = t.readVarint() == 3L // CANCELED
                            tf == 5 && tw == 2 -> routeId = t.readString()
                            else -> t.skip(tw)
                        }
                    }
                }
                f == 2 && w == 2 -> stus += stopTimeUpdate(r.sub())
                f == 4 && w == 0 -> ts = r.readVarint()
                f == 5 && w == 0 -> delay = r.readVarint().toInt()
                else -> r.skip(w)
            }
        }
        return RtTripUpdate(null, tripId, routeId, startDate, canceled, delay, ts, stus)
    }

    private fun stopTimeUpdate(r: ProtoReader): RtStopTimeUpdate {
        var seq: Int? = null; var stopId: String? = null; var skipped = false
        var arr: Pair<Int?, Long?> = null to null; var dep: Pair<Int?, Long?> = null to null
        while (r.hasMore()) {
            val (f, w) = r.readTag()
            when {
                f == 1 && w == 0 -> seq = r.readVarint().toInt()
                f == 2 && w == 2 -> arr = event(r.sub())
                f == 3 && w == 2 -> dep = event(r.sub())
                f == 4 && w == 2 -> stopId = r.readString()
                f == 5 && w == 0 -> skipped = r.readVarint() == 1L // SKIPPED
                else -> r.skip(w)
            }
        }
        return RtStopTimeUpdate(seq, stopId, arr.first, arr.second, dep.first, dep.second, skipped)
    }

    /** StopTimeEvent : delay (int32, 1), time (int64, 2). */
    private fun event(r: ProtoReader): Pair<Int?, Long?> {
        var delay: Int? = null; var time: Long? = null
        while (r.hasMore()) {
            val (f, w) = r.readTag()
            when {
                f == 1 && w == 0 -> delay = r.readVarint().toInt() // int32 négatif : varint 64 bits → toInt() correct
                f == 2 && w == 0 -> time = r.readVarint()
                else -> r.skip(w)
            }
        }
        return delay to time
    }
}
