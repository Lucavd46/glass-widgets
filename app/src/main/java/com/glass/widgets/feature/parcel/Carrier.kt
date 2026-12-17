package com.glass.widgets.feature.parcel


/**
 * Transporteurs reconnus. [laPosteApi] : suivi automatique possible via l'API officielle La Poste « Suivi v2 »
 * (couvre Colissimo, Chronopost et la lettre suivie). Les autres : mode manuel + page de suivi officielle.
 */
enum class Carrier(val label: String, val laPosteApi: Boolean, private val patterns: List<Regex>, private val trackingUrl: ((String) -> String)?) {
    LA_POSTE("La Poste / Colissimo", true, listOf(
        Regex("^\\d[A-Z]\\d{11}$"),          // Colissimo / lettre suivie : 6A12345678901, 8R…, 1K…
        Regex("^[A-Z]{2}\\d{9}FR$"),         // UPU S10 international déposé en France
    ), { "https://www.laposte.fr/outils/suivre-vos-envois?code=${enc(it)}" }),
    CHRONOPOST("Chronopost", true, listOf(
        Regex("^[A-Z]{2}\\d{9}(?!FR)[A-Z]{2}$"),
        Regex("^\\d{2}[A-Z]{2}\\d{9}$"),
    ), { "https://www.chronopost.fr/tracking-no-cms/suivi-page?listeNumerosLT=${enc(it)}" }),
    UPS("UPS", false, listOf(Regex("^1Z[0-9A-Z]{16}$")), { "https://www.ups.com/track?loc=fr_FR&tracknum=${enc(it)}" }),
    AMAZON("Amazon Logistics", false, listOf(Regex("^TBA\\d{12}$")), { "https://www.amazon.fr/gp/css/order-history" }),
    DHL("DHL", false, listOf(
        Regex("^JJD\\d{10,20}$"), Regex("^JVGL\\d{8,20}$"), Regex("^GM\\d{16,18}$"), Regex("^\\d{10}$"),
    ), { "https://www.dhl.com/fr-fr/home/tracking/tracking-parcel.html?submit=1&tracking-id=${enc(it)}" }),
    DPD("DPD", false, listOf(Regex("^\\d{14}$")), { "https://trace.dpd.fr/fr/trace/${enc(it)}" }),
    FEDEX("FedEx", false, listOf(Regex("^\\d{12}$"), Regex("^\\d{15}$"), Regex("^\\d{20}$")), { "https://www.fedex.com/fedextrack/?trknbr=${enc(it)}" }),
    GLS("GLS", false, listOf(Regex("^\\d{11}$"), Regex("^(?=.*[A-Z])(?=.*\\d)[A-Z0-9]{8}$")), { "https://gls-group.com/FR/fr/suivi-colis?match=${enc(it)}" }),
    MONDIAL_RELAY("Mondial Relay", false, listOf(Regex("^\\d{8}$")), { "https://www.mondialrelay.fr/suivi-de-colis/?NumeroExpedition=${enc(it)}" }),
    COLIS_PRIVE("Colis Privé", false, listOf(Regex("^\\d{16}$")), { "https://www.colisprive.com/moncolis/pages/detailColis.aspx?numColis=${enc(it)}" }),
    OTHER("Autre transporteur", false, emptyList(), null);

    fun matches(normalized: String) = patterns.any { it.matches(normalized) }
    fun trackingPage(number: String): String? = trackingUrl?.invoke(normalize(number))

    companion object {
        fun normalize(raw: String): String = raw.uppercase().filter { it.isLetterOrDigit() }

        /** Transporteurs compatibles, du plus probable au moins probable. Vide si inconnu. */
        fun detect(raw: String): List<Carrier> {
            val n = normalize(raw)
            if (n.length < 8) return emptyList()
            return entries.filter { it != OTHER && it.matches(n) }
        }

        fun fromName(name: String?): Carrier = entries.firstOrNull { it.name == name } ?: OTHER

        private fun enc(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")
    }
}

enum class ParcelStatus(val label: String, val emoji: String, val final: Boolean = false) {
    UNKNOWN("En attente d'informations", "📦"),
    INFO_RECEIVED("Annoncé par l'expéditeur", "🧾"),
    IN_TRANSIT("En transit", "🚚"),
    OUT_FOR_DELIVERY("En cours de livraison", "🛵"),
    READY_FOR_PICKUP("Disponible en point de retrait", "🏪"),
    PROBLEM("Incident", "⚠️"),
    RETURNED("Retourné à l'expéditeur", "↩️", final = true),
    DELIVERED("Livré", "✅", final = true);

    companion object {
        fun fromName(n: String?) = entries.firstOrNull { it.name == n } ?: UNKNOWN

        /** Codes d'événements La Poste (DR1, PC1, ET1…, MD2, AG1, DI1, ND1, RE1…). */
        fun fromLaPosteCode(code: String?): ParcelStatus {
            val c = code?.uppercase().orEmpty()
            return when {
                c.startsWith("DI") -> DELIVERED
                c.startsWith("AG") -> READY_FOR_PICKUP
                c.startsWith("MD") -> OUT_FOR_DELIVERY
                c.startsWith("RE") -> RETURNED
                c.startsWith("ND") || c == "PB1" || c == "DO3" -> PROBLEM
                c.startsWith("DR") -> INFO_RECEIVED
                c.isEmpty() -> UNKNOWN
                else -> IN_TRANSIT
            }
        }
    }
}
