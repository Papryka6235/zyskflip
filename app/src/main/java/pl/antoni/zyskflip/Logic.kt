package pl.antoni.zyskflip

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.round

/**
 * Czysta logika ZyskFlip (bez Androida) - testowana na JVM w tests/.
 *
 * Zasady Vinted PL (wartosci "zwykle", edytowalne w aplikacji, moga sie zmienic):
 * - sprzedajacy placi 0 zl prowizji, dostaje 100% swojej ceny do Portfela Vinted,
 * - kupujacy placi obowiazkowa oplate Vinted (zwykle 5% ceny + 2,90 zl) i wysylke,
 * - platne dla sprzedajacego sa tylko opcjonalne promocje (Podbicie, Ekspozycja szafy),
 * - po sprzedazy jest 5 dni roboczych na nadanie paczki.
 */

object Fmt {
    fun zl(v: Double): String {
        val safe = if (v.isNaN() || v.isInfinite()) 0.0 else v
        val neg = safe < 0
        val abs = kotlin.math.abs(safe)
        val grosze = round(abs * 100).toLong()
        val zlote = grosze / 100
        val gr = (grosze % 100).toInt()
        val zlStr = zlote.toString().reversed().chunked(3).joinToString(" ").reversed()
        return (if (neg) "-" else "") + zlStr + "," + gr.toString().padStart(2, '0') + " zł"
    }

    fun pct(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "—"
        val r = round(v * 10) / 10.0
        val s = if (r == round(r)) r.toLong().toString()
        else String.format(Locale.US, "%.1f", r).replace('.', ',')
        return "$s%"
    }

    /** Parsuje kwote wpisana przez uzytkownika: "12,50", "12.50", " 12 zl " -> 12.5; puste/bledne -> 0. */
    fun parse(s: String?): Double {
        if (s.isNullOrBlank()) return 0.0
        val cleaned = s.trim().replace("zł", "").replace(" ", "").replace(',', '.')
        val v = cleaned.toDoubleOrNull() ?: return 0.0
        if (v.isNaN() || v.isInfinite()) return 0.0
        return v
    }

    fun dateStr(millis: Long): String {
        if (millis <= 0) return "—"
        return SimpleDateFormat("dd.MM.yyyy", Locale("pl", "PL")).format(Date(millis))
    }

    fun monthKey(millis: Long): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(Date(millis))

    fun monthLabel(key: String): String {
        val names = listOf(
            "sty", "lut", "mar", "kwi", "maj", "cze",
            "lip", "sie", "wrz", "paź", "lis", "gru"
        )
        val parts = key.split("-")
        if (parts.size != 2) return key
        val m = parts[1].toIntOrNull() ?: return key
        if (m !in 1..12) return key
        return names[m - 1] + " " + parts[0].takeLast(2)
    }
}

data class CalcInput(
    val buyPrice: Double = 0.0,        // cena zakupu (0 = rzecz z wlasnej szafy)
    val sellPrice: Double = 0.0,       // cena sprzedazy / wystawienia
    val washing: Double = 0.0,         // pranie / czyszczenie
    val repair: Double = 0.0,          // naprawa
    val packaging: Double = 0.0,       // pakowanie
    val travel: Double = 0.0,          // dojazd do paczkomatu
    val otherCosts: Double = 0.0,      // inne koszty wlasne
    val promotion: Double = 0.0,       // Podbicie / Ekspozycja szafy (opcjonalne)
    val buyerFeePct: Double = 5.0,     // oplata Vinted kupujacego: zwykle 5%
    val buyerFeeFixed: Double = 2.90,  // ... + 2,90 zl
    val shipping: Double = 0.0         // wysylka placona przez kupujacego
)

data class CalcResult(
    val totalCosts: Double,      // zakup + koszty wlasne + promocja
    val ownCosts: Double,        // koszty wlasne bez zakupu i promocji
    val profit: Double,          // zysk na czysto (sprzedajacy dostaje 100% ceny)
    val marginPct: Double?,      // zysk / cena sprzedazy
    val roiPct: Double?,         // zysk / cena zakupu (null gdy zakup = 0)
    val buyerFee: Double,        // oplata Vinted placona przez kupujacego
    val buyerTotal: Double,      // ile lacznie zaplaci kupujacy
    val verdict: String          // werdykt
)

object Calc {
    fun compute(i: CalcInput): CalcResult {
        val own = max(0.0, i.washing) + max(0.0, i.repair) + max(0.0, i.packaging) +
            max(0.0, i.travel) + max(0.0, i.otherCosts)
        val total = max(0.0, i.buyPrice) + own + max(0.0, i.promotion)
        val sell = max(0.0, i.sellPrice)
        val profit = sell - total
        val margin = if (sell > 0) profit / sell * 100.0 else null
        val roi = if (i.buyPrice > 0) profit / i.buyPrice * 100.0 else null
        val feePct = i.buyerFeePct.coerceIn(0.0, 100.0)
        val fee = if (sell > 0) sell * feePct / 100.0 + max(0.0, i.buyerFeeFixed) else 0.0
        val buyerTotal = sell + fee + max(0.0, i.shipping)
        return CalcResult(total, own, profit, margin, roi, fee, buyerTotal, verdict(profit, margin))
    }

    fun verdict(profit: Double, marginPct: Double?): String = when {
        profit <= 0 -> "Strata — nie opłaca się"
        profit < 10 || (marginPct != null && marginPct < 20) -> "Słaby zarobek"
        profit < 30 || (marginPct != null && marginPct < 40) -> "OK"
        else -> "Dobry flip"
    }

    /** Cena minimalna, przy ktorej zysk = docelowy (sprzedajacy nie placi prowizji). */
    fun minPriceForProfit(i: CalcInput, targetProfit: Double): Double {
        val r = compute(i.copy(sellPrice = 0.0))
        return max(0.0, r.totalCosts + targetProfit)
    }

    /** Maksymalna cena zakupu przy danej cenie sprzedazy i docelowym zysku. */
    fun maxBuyPrice(i: CalcInput, targetProfit: Double): Double {
        val own = max(0.0, i.washing) + max(0.0, i.repair) + max(0.0, i.packaging) +
            max(0.0, i.travel) + max(0.0, i.otherCosts) + max(0.0, i.promotion)
        return max(0.0, max(0.0, i.sellPrice) - own - targetProfit)
    }

    /** Zysk przy ofercie kupujacego nizszej o dany procent od ceny wystawienia. */
    fun profitAtOffer(i: CalcInput, discountPct: Double): Pair<Double, Double> {
        val offer = max(0.0, i.sellPrice) * (1.0 - discountPct.coerceIn(0.0, 100.0) / 100.0)
        val profit = compute(i.copy(sellPrice = offer)).profit
        return offer to profit
    }

    /** Cena wystawienia z zapasem: chcesz dostac X, wystawiasz X + zapas%. */
    fun listingWithBuffer(want: Double, bufferPct: Double): Double =
        max(0.0, want) * (1.0 + max(0.0, bufferPct) / 100.0)

    /** Sugerowana cena wg ceny sklepowej i stanu (podpowiedz cenowa Vinted). */
    fun suggestedRange(shopPrice: Double, condition: String): Pair<Double, Double> {
        val p = max(0.0, shopPrice)
        return when (condition) {
            "Nowy z metką", "Nowy bez metki" -> (p * 0.60) to (p * 0.80)
            "Bardzo dobry" -> (p * 0.40) to (p * 0.60)
            else -> (p * 0.20) to (p * 0.40) // Dobry / Zadowalajacy
        }
    }

    /** Nowa cena i zysk po obnizce ceny wystawienia o dany procent. */
    fun afterDiscount(price: Double, totalCosts: Double, discountPct: Double): Pair<Double, Double> {
        val newPrice = max(0.0, price) * (1.0 - discountPct.coerceIn(0.0, 100.0) / 100.0)
        return newPrice to (newPrice - totalCosts)
    }
}

// ---------------------------------------------------------------- model rzeczy

object Status {
    const val PREPARE = "Do przygotowania"
    const val LISTED = "Wystawione"
    const val SOLD_SHIP = "Sprzedane – do wysyłki"
    const val SENT = "Wysłane"
    const val DONE = "Zakończone"
    val ALL = listOf(PREPARE, LISTED, SOLD_SHIP, SENT, DONE)
}

object Conditions {
    val ALL = listOf("Nowy z metką", "Nowy bez metki", "Bardzo dobry", "Dobry", "Zadowalający")
}

object Categories {
    val ALL = listOf(
        "Ubrania damskie", "Ubrania męskie", "Ubrania dziecięce", "Buty",
        "Torby i plecaki", "Akcesoria", "Elektronika", "Dom i ogród",
        "Książki i media", "Zabawki", "Sport", "Uroda", "Inne"
    )
}

object ParcelSizes {
    val ALL = listOf("Mała", "Średnia", "Duża")
}

data class Item(
    var id: Long = System.currentTimeMillis(),
    var name: String = "",
    var brand: String = "",
    var category: String = "Inne",
    var size: String = "",
    var condition: String = "Bardzo dobry",
    var color: String = "",
    var buyPrice: Double = 0.0,
    var costs: Double = 0.0,          // koszty wlasne (pranie, pakowanie itd.)
    var promotion: Double = 0.0,      // Podbicie / Ekspozycja
    var listPrice: Double = 0.0,      // cena wystawienia
    var sellPrice: Double = 0.0,      // cena sprzedazy (po negocjacjach)
    var status: String = Status.PREPARE,
    var addedAt: Long = System.currentTimeMillis(),
    var listedAt: Long = 0,
    var soldAt: Long = 0,
    var sentAt: Long = 0,
    var parcelSize: String = "Mała",
    var notes: String = "",
    var sample: Boolean = false,
    // v1.2: zrodlo zakupu, miejsce przechowywania, link do ogloszenia
    // (link tylko zapisywany - aplikacja nie pobiera jego tresci),
    // nazwa pliku zdjecia w pamieci aplikacji i historia ceny wystawienia.
    var source: String = "",
    var storage: String = "",
    var listingUrl: String = "",
    var photoFile: String = "",
    var priceHistory: MutableList<PriceChange> = mutableListOf(),
    // base64 zdjecia tylko przejsciowo przy eksporcie/imporcie kopii
    var photoData: String = ""
) {
    val totalCosts: Double get() = max(0.0, buyPrice) + max(0.0, costs) + max(0.0, promotion)
    val isSold: Boolean get() = status == Status.SOLD_SHIP || status == Status.SENT || status == Status.DONE
    /** Przewidywany zysk (przed sprzedaza) albo zrealizowany (po sprzedazy). */
    val profit: Double get() = (if (isSold && sellPrice > 0) sellPrice else listPrice) - totalCosts
    fun daysListed(now: Long = System.currentTimeMillis()): Int =
        if (listedAt > 0) ((now - listedAt) / 86_400_000L).toInt().coerceAtLeast(0) else 0
    fun isStale14(now: Long = System.currentTimeMillis()): Boolean =
        status == Status.LISTED && daysListed(now) > 14
    fun isStale30(now: Long = System.currentTimeMillis()): Boolean =
        status == Status.LISTED && daysListed(now) > 30
}

object ShipDeadline {
    /** Termin nadania: 5 dni roboczych od sprzedazy (bez sobot i niedziel;
     *  swieta nie sa uwzgledniane - to tylko przypomnienie w aplikacji). */
    fun deadline(soldAt: Long, businessDays: Int = 5): Long {
        if (soldAt <= 0) return 0
        val cal = Calendar.getInstance()
        cal.timeInMillis = soldAt
        var added = 0
        while (added < businessDays) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
            val dow = cal.get(Calendar.DAY_OF_WEEK)
            if (dow != Calendar.SATURDAY && dow != Calendar.SUNDAY) added++
        }
        return cal.timeInMillis
    }

    /** Ile dni kalendarzowych zostalo do terminu (ujemne = po terminie). */
    fun daysLeft(soldAt: Long, now: Long = System.currentTimeMillis()): Int {
        val dl = deadline(soldAt)
        if (dl == 0L) return 0
        val startOfDay = { t: Long ->
            val c = Calendar.getInstance(); c.timeInMillis = t
            c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0)
            c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0); c.timeInMillis
        }
        return ((startOfDay(dl) - startOfDay(now)) / 86_400_000L).toInt()
    }
}

// ---------------------------------------------------------------- statystyki

data class Stats(
    val invested: Double,
    val expectedProfit: Double,
    val realizedProfit: Double,
    val soldCount: Int,
    val listedCount: Int,
    val toShipCount: Int,
    val staleCount: Int,
    val avgDaysToSell: Double?,
    val best: Item?,
    val worst: Item?,
    val profitByMonth: List<Pair<String, Double>>,
    val profitByCategory: List<Pair<String, Double>>,
    val yearSalesCount: Int,
    val yearSalesSum: Double
)

object StatsCalc {
    fun compute(items: List<Item>, now: Long = System.currentTimeMillis()): Stats {
        val sold = items.filter { it.isSold }
        val unsold = items.filter { !it.isSold }
        val invested = unsold.sumOf { it.totalCosts }
        val expected = unsold.filter { it.listPrice > 0 }.sumOf { it.profit }
        val realized = sold.sumOf { it.profit }
        val durations = sold.filter { it.listedAt > 0 && it.soldAt >= it.listedAt }
            .map { (it.soldAt - it.listedAt) / 86_400_000.0 }
        val byMonth = sold.filter { it.soldAt > 0 }
            .groupBy { Fmt.monthKey(it.soldAt) }
            .mapValues { e -> e.value.sumOf { it.profit } }
            .entries.sortedBy { it.key }.takeLast(6)
            .map { it.key to it.value }
        val byCat = sold.groupBy { it.category }
            .mapValues { e -> e.value.sumOf { it.profit } }
            .entries.sortedByDescending { it.value }
            .map { it.key to it.value }
        val year = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
        val yearSold = sold.filter {
            it.soldAt > 0 && Calendar.getInstance().apply { timeInMillis = it.soldAt }
                .get(Calendar.YEAR) == year
        }
        return Stats(
            invested = invested,
            expectedProfit = expected,
            realizedProfit = realized,
            soldCount = sold.size,
            listedCount = items.count { it.status == Status.LISTED },
            toShipCount = items.count { it.status == Status.SOLD_SHIP },
            staleCount = items.count { it.isStale30(now) },
            avgDaysToSell = if (durations.isEmpty()) null else durations.average(),
            best = sold.maxByOrNull { it.profit },
            worst = sold.minByOrNull { it.profit },
            profitByMonth = byMonth,
            profitByCategory = byCat,
            yearSalesCount = yearSold.size,
            yearSalesSum = yearSold.sumOf { if (it.sellPrice > 0) it.sellPrice else it.listPrice }
        )
    }

    fun profitThisMonth(items: List<Item>, now: Long = System.currentTimeMillis()): Double {
        val key = Fmt.monthKey(now)
        return items.filter { it.isSold && it.soldAt > 0 && Fmt.monthKey(it.soldAt) == key }
            .sumOf { it.profit }
    }
}

// ---------------------------------------------------------------- generator ogloszenia

data class ListingInput(
    val brand: String = "",
    val name: String = "",
    val category: String = "",
    val size: String = "",
    val condition: String = "Bardzo dobry",
    val color: String = "",
    val material: String = "",
    val dimensions: String = "",
    val flaws: String = "",
    val reason: String = "",
    val parcelSize: String = "Mała"
)

object ListingGen {
    private fun clean(s: String) = s.trim().replace(Regex("\\s+"), " ")

    fun titles(i: ListingInput): List<String> {
        val brand = clean(i.brand); val name = clean(i.name)
        val size = clean(i.size); val color = clean(i.color); val cond = clean(i.condition)
        val base = listOf(brand, name).filter { it.isNotEmpty() }.joinToString(" ")
        val t1 = listOf(base, size.takeIf { it.isNotEmpty() }?.let { "rozmiar $it" } ?: "")
            .filter { it.isNotEmpty() }.joinToString(" – ")
        val t2 = listOf(base, color, cond.lowercase()).filter { it.isNotEmpty() }.joinToString(", ")
        val t3 = listOf(name, brand, size.takeIf { it.isNotEmpty() }?.let { "r. $it" } ?: "", color)
            .filter { it.isNotEmpty() }.joinToString(" ")
        return listOf(t1, t2, t3).map { it.replaceFirstChar { c -> c.uppercase() } }
            .filter { it.isNotBlank() }.distinct()
            .ifEmpty { listOf("Rzecz na sprzedaż") }
    }

    fun description(i: ListingInput, premium: Boolean): String {
        val sb = StringBuilder()
        val title = titles(i).first()
        sb.append(title).append("\n\n")
        val facts = mutableListOf<Pair<String, String>>()
        if (clean(i.brand).isNotEmpty()) facts += "Marka" to clean(i.brand)
        if (clean(i.size).isNotEmpty()) facts += "Rozmiar" to clean(i.size)
        facts += "Stan" to clean(i.condition)
        if (clean(i.color).isNotEmpty()) facts += "Kolor" to clean(i.color)
        if (clean(i.material).isNotEmpty()) facts += "Materiał / skład" to clean(i.material)
        if (clean(i.dimensions).isNotEmpty()) facts += "Wymiary" to clean(i.dimensions)
        if (clean(i.category).isNotEmpty()) facts += "Kategoria" to clean(i.category)
        for ((k, v) in facts) sb.append("• ").append(k).append(": ").append(v).append("\n")
        sb.append("\n")
        if (clean(i.flaws).isNotEmpty()) {
            sb.append("Wady (uczciwie): ").append(clean(i.flaws))
                .append(" — widoczne na zdjęciach.\n\n")
        } else {
            sb.append("Bez wad — stan zgodny z opisem i zdjęciami.\n\n")
        }
        if (premium) {
            if (clean(i.reason).isNotEmpty()) {
                sb.append("Powód sprzedaży: ").append(clean(i.reason)).append(".\n\n")
            }
            sb.append("Wysyłam szybko po zakupie, paczka starannie zapakowana. ")
            sb.append("Rozmiar paczki: ").append(clean(i.parcelSize).lowercase()).append(".\n")
            sb.append("Zapraszam do zakupu przez przycisk „Kup teraz” — ")
            sb.append("płatność i wysyłka bezpiecznie przez Vinted. ")
            sb.append("Przy zakupie kilku rzeczy z mojej szafy chętnie zrobię rabat na zestaw.\n")
            sb.append("Masz pytanie o wymiary lub stan? Napisz — odpowiadam na bieżąco.")
        } else {
            sb.append("Wysyłka przez Vinted, paczka: ")
                .append(clean(i.parcelSize).lowercase()).append(". Zapraszam!")
        }
        return sb.toString().trim()
    }

    val photoChecklist = listOf(
        "Przód rzeczy w dobrym świetle dziennym",
        "Tył rzeczy",
        "Metka z rozmiarem i składem",
        "Wady i ślady użytkowania z bliska",
        "Rzecz na sobie albo na wieszaku",
        "Zbliżenie materiału / faktury",
        "Tło czyste, bez bałaganu w kadrze"
    )

    val shipChecklist = listOf(
        "Zdjęcie rzeczy i paczki przed nadaniem",
        "Etykieta / kod nadania zgodny z zamówieniem",
        "Paczka dobrze zabezpieczona i zaklejona",
        "Nadanie w terminie (5 dni roboczych od sprzedaży)",
        "Potwierdzenie nadania zachowane do zakończenia transakcji"
    )
}

// ---------------------------------------------------------------- szablony odpowiedzi

object ReplyTemplates {
    fun lowOffer(myPrice: String, counter: String): String =
        "Cześć! Dziękuję za ofertę. Za ${myPrice.ifBlank { "tę kwotę" }} niestety nie sprzedam, " +
            "ale mogę zejść do ${counter.ifBlank { "… zł" }}. Daj znać, czy pasuje — " +
            "chętnie wyślę jeszcze dziś. Pozdrawiam!"

    fun bundleDiscount(pct: String): String =
        "Cześć! Jasne — przy zakupie zestawu z mojej szafy dam ${pct.ifBlank { "10" }}% rabatu. " +
            "Dodaj rzeczy do zestawu, a rabat naliczy się przy zamówieniu. Zapraszam!"

    fun shippingInfo(whenText: String): String =
        "Cześć! Dziękuję za zakup. Paczkę nadam ${whenText.ifBlank { "najpóźniej jutro" }} " +
            "i dam znać, gdy ruszy w drogę. Miłego dnia!"

    fun sizeCondition(details: String): String =
        "Cześć! ${details.ifBlank { "Wymiary i stan są dokładnie takie jak w opisie i na zdjęciach." }} " +
            "Jeśli chcesz, mogę dosłać dodatkowe zdjęcie. Pozdrawiam!"
}

// ---------------------------------------------------------------- CSV / JSON

object Exporter {
    private fun csvCell(s: String): String =
        "\"" + s.replace("\"", "\"\"") + "\""

    fun toCsv(items: List<Item>): String {
        val head = listOf(
            "nazwa", "marka", "kategoria", "rozmiar", "stan", "kolor", "status",
            "cena_zakupu", "koszty", "promocja", "cena_wystawienia", "cena_sprzedazy",
            "zysk", "data_wystawienia", "data_sprzedazy", "rozmiar_paczki", "notatki",
            "zrodlo_zakupu", "miejsce_przechowywania", "link_do_ogloszenia"
        ).joinToString(";")
        val rows = items.map { it ->
            listOf(
                it.name, it.brand, it.category, it.size, it.condition, it.color, it.status,
                num(it.buyPrice), num(it.costs), num(it.promotion), num(it.listPrice),
                num(it.sellPrice), num(it.profit),
                if (it.listedAt > 0) Fmt.dateStr(it.listedAt) else "",
                if (it.soldAt > 0) Fmt.dateStr(it.soldAt) else "",
                it.parcelSize, it.notes, it.source, it.storage, it.listingUrl
            ).joinToString(";") { c -> csvCell(c) }
        }
        return (listOf(head) + rows).joinToString("\n")
    }

    private fun num(v: Double): String =
        String.format(Locale.US, "%.2f", if (v.isNaN() || v.isInfinite()) 0.0 else v)
            .replace('.', ',')
}

/** Minimalny JSON dla kopii zapasowej (bez bibliotek zewnetrznych). */
object BackupJson {
    fun encode(items: List<Item>, includePhotos: Boolean = false): String {
        val sb = StringBuilder()
        sb.append("{\"app\":\"ZyskFlip\",\"version\":2,\"items\":[")
        items.forEachIndexed { idx, it ->
            if (idx > 0) sb.append(",")
            sb.append("{")
            fun s(k: String, v: String) { sb.append("\"$k\":\"").append(esc(v)).append("\",") }
            fun n(k: String, v: Double) { sb.append("\"$k\":").append(v).append(",") }
            fun l(k: String, v: Long) { sb.append("\"$k\":").append(v).append(",") }
            l("id", it.id); s("name", it.name); s("brand", it.brand); s("category", it.category)
            s("size", it.size); s("condition", it.condition); s("color", it.color)
            n("buyPrice", it.buyPrice); n("costs", it.costs); n("promotion", it.promotion)
            n("listPrice", it.listPrice); n("sellPrice", it.sellPrice); s("status", it.status)
            l("addedAt", it.addedAt); l("listedAt", it.listedAt); l("soldAt", it.soldAt)
            l("sentAt", it.sentAt); s("parcelSize", it.parcelSize); s("notes", it.notes)
            s("source", it.source); s("storage", it.storage); s("listingUrl", it.listingUrl)
            s("photoFile", it.photoFile)
            sb.append("\"priceHistory\":[")
            it.priceHistory.forEachIndexed { hi, h ->
                if (hi > 0) sb.append(",")
                sb.append("{\"at\":").append(h.at).append(",\"price\":").append(h.price).append("}")
            }
            sb.append("],")
            if (includePhotos && it.photoData.isNotEmpty()) s("photoData", it.photoData)
            sb.append("\"sample\":").append(it.sample)
            sb.append("}")
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")

    /** Parsuje kopie zapasowa; zwraca null przy blednym pliku. */
    fun decode(text: String): List<Item>? {
        // walidacja importu: limit rozmiaru pliku i liczby rzeczy
        if (text.length > 30_000_000) return null
        return try {
            val root = MiniJson.parse(text) as? Map<*, *> ?: return null
            val arr = root["items"] as? List<*> ?: return null
            if (arr.size > 10_000) return null
            arr.mapNotNull { entry ->
                val m = entry as? Map<*, *> ?: return@mapNotNull null
                fun s(k: String) = ((m[k] as? String) ?: "").take(500)
                fun n(k: String): Double {
                    val v = (m[k] as? Number)?.toDouble() ?: 0.0
                    return if (v.isNaN() || v.isInfinite()) 0.0
                    else v.coerceIn(-1_000_000.0, 1_000_000.0)
                }
                fun l(k: String) = (m[k] as? Number)?.toLong() ?: 0L
                Item(
                    id = if (l("id") > 0) l("id") else System.currentTimeMillis(),
                    name = s("name"), brand = s("brand"),
                    category = s("category").ifBlank { "Inne" },
                    size = s("size"), condition = s("condition").ifBlank { "Bardzo dobry" },
                    color = s("color"), buyPrice = n("buyPrice"), costs = n("costs"),
                    promotion = n("promotion"), listPrice = n("listPrice"),
                    sellPrice = n("sellPrice"),
                    status = s("status").takeIf { it in Status.ALL } ?: Status.PREPARE,
                    addedAt = l("addedAt"), listedAt = l("listedAt"), soldAt = l("soldAt"),
                    sentAt = l("sentAt"), parcelSize = s("parcelSize").ifBlank { "Mała" },
                    notes = s("notes"), sample = m["sample"] as? Boolean ?: false,
                    source = s("source"), storage = s("storage"),
                    listingUrl = s("listingUrl").take(1000),
                    photoFile = s("photoFile").filter { it.isLetterOrDigit() || it in "._-" }.take(80),
                    priceHistory = ((m["priceHistory"] as? List<*>) ?: emptyList<Any>())
                        .take(200).mapNotNull { h ->
                            val hm = h as? Map<*, *> ?: return@mapNotNull null
                            val at = (hm["at"] as? Number)?.toLong() ?: 0L
                            val pr = (hm["price"] as? Number)?.toDouble() ?: 0.0
                            if (at > 0 && pr >= 0 && !pr.isNaN() && !pr.isInfinite())
                                PriceChange(at, pr.coerceAtMost(1_000_000.0)) else null
                        }.toMutableList(),
                    photoData = ((m["photoData"] as? String) ?: "")
                        .takeIf { it.length <= 3_000_000 } ?: ""
                )
            }
        } catch (e: Exception) {
            null
        }
    }
}

/** Bardzo maly parser JSON (obiekty, tablice, stringi, liczby, bool, null). */
object MiniJson {
    fun parse(text: String): Any? {
        val p = Parser(text)
        val v = p.value()
        p.ws()
        if (!p.end()) throw IllegalArgumentException("nadmiar danych")
        return v
    }

    private class Parser(val s: String) {
        var i = 0
        fun end() = i >= s.length
        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }
        fun value(): Any? {
            ws()
            if (end()) throw IllegalArgumentException("pusty JSON")
            return when (s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> num()
            }
        }
        fun expect(word: String) {
            if (!s.startsWith(word, i)) throw IllegalArgumentException("oczekiwano $word")
            i += word.length
        }
        fun obj(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            i++; ws()
            if (!end() && s[i] == '}') { i++; return map }
            while (true) {
                ws(); val key = str(); ws()
                if (end() || s[i] != ':') throw IllegalArgumentException("oczekiwano :")
                i++; map[key] = value(); ws()
                if (end()) throw IllegalArgumentException("niezamkniety obiekt")
                if (s[i] == ',') { i++; continue }
                if (s[i] == '}') { i++; return map }
                throw IllegalArgumentException("oczekiwano , lub }")
            }
        }
        fun arr(): List<Any?> {
            val list = mutableListOf<Any?>()
            i++; ws()
            if (!end() && s[i] == ']') { i++; return list }
            while (true) {
                list += value(); ws()
                if (end()) throw IllegalArgumentException("niezamknieta tablica")
                if (s[i] == ',') { i++; continue }
                if (s[i] == ']') { i++; return list }
                throw IllegalArgumentException("oczekiwano , lub ]")
            }
        }
        fun str(): String {
            if (end() || s[i] != '"') throw IllegalArgumentException("oczekiwano stringa")
            i++
            val sb = StringBuilder()
            while (i < s.length) {
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (i >= s.length) break
                        when (val e = s[i++]) {
                            '"' -> sb.append('"'); '\\' -> sb.append('\\')
                            '/' -> sb.append('/'); 'n' -> sb.append('\n')
                            'r' -> sb.append('\r'); 't' -> sb.append('\t')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> {
                                if (i + 4 > s.length) throw IllegalArgumentException("zly \\u")
                                sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4
                            }
                            else -> throw IllegalArgumentException("zla sekwencja \\$e")
                        }
                    }
                    else -> sb.append(c)
                }
            }
            throw IllegalArgumentException("niezamkniety string")
        }
        fun num(): Double {
            val start = i
            while (i < s.length && s[i] in "-+0123456789.eE") i++
            if (start == i) throw IllegalArgumentException("oczekiwano liczby")
            return s.substring(start, i).toDouble()
        }
    }
}

// ---------------------------------------------------------------- odblokowanie rewarded

/**
 * Model monetyzacji: klasyczne dane zawsze za darmo, rozbudowane dane
 * odblokowywane jedna reklama z nagroda na 24 godziny.
 * Dane uzytkownika nigdy nie znikaja - blokowany jest tylko dostep
 * do rozbudowanych widokow/funkcji.
 */
object Unlock {
    const val DURATION_MS = 24L * 60 * 60 * 1000 // 24 godziny

    fun isUnlocked(until: Long, now: Long = System.currentTimeMillis()): Boolean =
        until > now

    /** Przyznaje odblokowanie na pelne 24 h od obejrzenia reklamy.
     *  Kolejna reklama resetuje czas do pelnych 24 h (nie skraca aktywnego). */
    fun grant(currentUntil: Long, now: Long = System.currentTimeMillis()): Long =
        max(currentUntil, now + DURATION_MS)

    /** Pozostaly czas w milisekundach (min. 0). */
    fun remainingMs(until: Long, now: Long = System.currentTimeMillis()): Long =
        max(0L, until - now)

    fun remainingLabel(until: Long, now: Long = System.currentTimeMillis()): String {
        val ms = remainingMs(until, now)
        if (ms <= 0) return "Rozbudowane dane zablokowane"
        val totalMin = (ms + 59_999L) / 60_000L
        val h = totalMin / 60
        val m = totalMin % 60
        val time = if (h > 0) "$h h $m min" else "$m min"
        return "Rozbudowane dane aktywne jeszcze $time"
    }
}

/**
 * Wybor zrodla reklamy z nagroda (waterfall): Start.io jako glowne zrodlo
 * w APK z GitHuba (AdMob nie serwuje reklam do niezweryfikowanej aplikacji
 * spoza Google Play), AdMob jako zapasowe. Kolejnosc jest czysta logika,
 * testowana jednostkowo.
 */
object AdWaterfall {
    enum class Source { STARTIO, ADMOB }

    fun order(startIoEnabled: Boolean, admobEnabled: Boolean): List<Source> {
        val out = mutableListOf<Source>()
        if (startIoEnabled) out += Source.STARTIO
        if (admobEnabled) out += Source.ADMOB
        return out
    }
}

/**
 * Bramka nagrody: nagroda przyznawana DOKLADNIE RAZ i tylko po callbacku
 * ukonczenia reklamy (onVideoCompleted / onUserEarnedReward). Zamkniecie
 * reklamy przed koncem, blad ladowania i podwojne callbacki nie przyznaja
 * nagrody. Czysta logika - testowana jednostkowo.
 */
class RewardGate {
    var rewarded: Boolean = false
        private set
    var finished: Boolean = false
        private set

    /** Callback ukonczenia reklamy. true = nagrode nalezy przyznac teraz. */
    fun onVideoCompleted(): Boolean {
        if (finished) return false
        finished = true
        rewarded = true
        return true
    }

    /** Reklama wyswietlona i zamknieta przed koncem: brak nagrody, brak fallbacku. */
    fun onClosedWithoutReward() {
        finished = true
    }

    /** Zrodlo niedostepne (blad ladowania/wyswietlenia): mozna probowac nastepne. */
    fun onSourceUnavailable(): Boolean = !finished
}

/**
 * Zgoda na personalizacje reklam z ciagu IAB TCF (UMP zapisuje
 * IABTCF_PurposeConsents w SharedPreferences). Personalizacja tylko przy
 * zgodach na cele 1 (przechowywanie/dostep), 3 (profil) i 4 (wybor
 * spersonalizowanych reklam). Poza EOG zgoda UMP nie jest wymagana.
 */
object AdConsent {
    fun personalizedFromTcf(purposeConsents: String?, consentNotRequired: Boolean): Boolean {
        if (consentNotRequired) return true
        val s = purposeConsents ?: return false
        fun purpose(n: Int): Boolean = s.length >= n && s[n - 1] == '1'
        return purpose(1) && purpose(3) && purpose(4)
    }
}

/**
 * Limity reklamy pelnoekranowej (interstitial Start.io): maks. 1 na 5 minut
 * i maks. 3 dziennie, tylko po zakonczonej akcji uzytkownika. Czysta logika
 * z wstrzykiwanym czasem i kluczem dnia - testowana jednostkowo.
 */
object InterstitialCap {
    const val MIN_INTERVAL_MS = 5L * 60 * 1000
    const val MAX_PER_DAY = 3

    /** Stan zapisywany w preferencjach: ostatni pokaz, dzien, licznik dnia. */
    data class State(val lastShownMs: Long = 0L, val dayKey: String = "",
                     val countToday: Int = 0)

    fun canShow(state: State, now: Long, todayKey: String,
                enabled: Boolean = true): Boolean {
        if (!enabled) return false
        if (state.lastShownMs > 0 && now - state.lastShownMs < MIN_INTERVAL_MS) return false
        val count = if (state.dayKey == todayKey) state.countToday else 0
        return count < MAX_PER_DAY
    }

    /** Nowy stan po faktycznym wyswietleniu reklamy. */
    fun recordShown(state: State, now: Long, todayKey: String): State {
        val count = if (state.dayKey == todayKey) state.countToday else 0
        return State(lastShownMs = now, dayKey = todayKey, countToday = count + 1)
    }
}

/** Podzial funkcji: klasyczne (darmowe) vs rozbudowane (po reklamie z nagroda). */
object Features {
    val FREE = listOf(
        "kalkulator_podstawowy", "magazyn_bez_limitu", "generator_podstawowy",
        "checklisty", "szablony_podstawowe", "statystyki_pulpit", "ocena_oferty",
        "przypomnienia_wysylki", "kopia_zapasowa", "import_csv", "zdjecia_rzeczy",
        // v1.4 darmowe (F1-F10)
        "mini_status_dac7", "podglad_historii_ceny", "duplikowanie_rzeczy",
        "autouzupelnianie", "sortowanie_listy", "cofanie_usuniecia",
        "skroty_aplikacji", "statystyki_podstawowe"
    )
    val EXTENDED = listOf(
        "statystyki_szczegolowe", "symulator_negocjacji", "symulator_obnizek",
        "sugerowana_cena", "cena_z_zapasem", "licznik_roczny_dac7",
        "eksport_csv", "generator_premium",
        "szablony_wszystkie", "kalkulator_zestawow",
        // v1.4 rozbudowane (bez statystyk wg marki - decyzja Antoniego)
        "statystyki_wg_zrodla", "ocena_oferty_v2", "cele_i_prognoza",
        "generator_v2", "plan_akcji_zalegajacych"
    )
    fun isExtended(feature: String): Boolean = feature in EXTENDED
    fun canUse(feature: String, unlockUntil: Long, now: Long = System.currentTimeMillis()): Boolean =
        !isExtended(feature) || Unlock.isUnlocked(unlockUntil, now)
}

/** Kalkulator rabatow na zestawy (rozbudowane dane). */
object BundleCalc {
    fun totalAfterDiscount(prices: List<Double>, discountPct: Double): Double {
        val sum = prices.sumOf { max(0.0, it) }
        return sum * (1.0 - discountPct.coerceIn(0.0, 100.0) / 100.0)
    }
}

// ---------------------------------------------------------------- ocena oferty (v1.1)

/**
 * Bezpieczna "Ocena oferty": uzytkownik recznie wpisuje cene znalezionej
 * oferty, cene sklepowa, stan i koszty. Aplikacja niczego nie pobiera
 * z Vinted (bez scrapingu i bez API) - ocenia tylko wpisane liczby.
 */
data class OfferEvalResult(
    val suggestedLow: Double,    // widełki ceny odsprzedaży wg stanu
    val suggestedHigh: Double,
    val suggestedMid: Double,    // środek widełek = zakładana cena odsprzedaży
    val profit: Double,          // zysk z odsprzedaży po kosztach
    val roiPct: Double?,         // zysk / cena oferty
    val discountPct: Double?,    // o ile % oferta jest tańsza od ceny sklepowej
    val maxBuyPrice: Double,     // maks. cena zakupu dla docelowego zysku
    val verdict: String          // Mega okazja / Dobra cena / Słaby interes
)

object OfferEval {
    fun evaluate(
        offerPrice: Double,
        shopPrice: Double,
        condition: String,
        costs: Double = 0.0,
        targetProfit: Double = 30.0
    ): OfferEvalResult {
        val offer = max(0.0, offerPrice)
        val shop = max(0.0, shopPrice)
        val own = max(0.0, costs)
        val (lo, hi) = Calc.suggestedRange(shop, condition)
        val mid = (lo + hi) / 2.0
        val profit = mid - offer - own
        val roi = if (offer > 0) profit / offer * 100.0 else null
        val discount = if (shop > 0) (1.0 - offer / shop) * 100.0 else null
        val maxBuy = max(0.0, mid - own - max(0.0, targetProfit))
        val verdict = when {
            shop <= 0 || offer <= 0 -> "Wpisz cenę oferty i cenę sklepową"
            profit >= 40 && (roi ?: 0.0) >= 60 -> "Mega okazja"
            profit >= 15 && (roi ?: 0.0) >= 25 -> "Dobra cena"
            else -> "Słaby interes"
        }
        return OfferEvalResult(lo, hi, mid, profit, roi, discount, maxBuy, verdict)
    }
}

// ---------------------------------------------------------------- przypomnienia wysyłki (v1.1)

/**
 * Plan lokalnych przypomnien o terminie nadania paczki (bez serwera):
 * dzien przed terminem o 9:00 i w dniu terminu o 9:00.
 * Zwraca tylko przyszle czasy; pusta lista = brak przypomnien.
 */
object ReminderPlan {
    fun reminderTimes(soldAt: Long, now: Long = System.currentTimeMillis()): List<Long> {
        val deadline = ShipDeadline.deadline(soldAt)
        if (deadline <= 0) return emptyList()
        val times = mutableListOf<Long>()
        for (daysBefore in listOf(1, 0)) {
            val cal = Calendar.getInstance()
            cal.timeInMillis = deadline
            cal.add(Calendar.DAY_OF_YEAR, -daysBefore)
            cal.set(Calendar.HOUR_OF_DAY, 9)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            if (cal.timeInMillis > now) times += cal.timeInMillis
        }
        return times
    }
}
