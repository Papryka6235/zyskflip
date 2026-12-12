package pl.antoni.zyskflip

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.max

/**
 * Logika v1.2 (czysta, bez Androida, testowana na JVM):
 * plan B na brak reklamy, przypomnienie o kopii, sprawdzanie aktualizacji,
 * import CSV, zalegajace z akcja + historia ceny, DAC7 v2, widzet wysylek.
 */

// ------------------------------------------------- widoczność przycisków dodawania

/**
 * Jeden przycisk dodawania rzeczy na ekran (poprawka UX v1.2.1):
 * pusty magazyn = tylko wielki przycisk w karcie pustego stanu,
 * po dodaniu pierwszej rzeczy = tylko górny/szybki przycisk.
 */
object AddButtonVisibility {
    /** Wielki „Dodaj pierwszą rzecz” w karcie pustego stanu. */
    fun showEmptyStateAdd(itemCount: Int): Boolean = itemCount <= 0

    /** Górny „Dodaj rzecz” na ekranie Rzeczy i szybka akcja na Pulpicie. */
    fun showRegularAdd(itemCount: Int): Boolean = itemCount > 0
}

// ---------------------------------------------------------------- historia ceny

data class PriceChange(val at: Long, val price: Double)

object PriceHistory {
    /** Dopisuje zmiane ceny wystawienia; ta sama cena z rzedu nie dubluje wpisu. */
    fun record(item: Item, newPrice: Double, now: Long = System.currentTimeMillis()) {
        if (newPrice <= 0) return
        val last = item.priceHistory.lastOrNull()
        if (last != null && kotlin.math.abs(last.price - newPrice) < 0.005) return
        item.priceHistory += PriceChange(now, newPrice)
        if (item.priceHistory.size > 200) {
            item.priceHistory = item.priceHistory.takeLast(200).toMutableList()
        }
    }

    fun label(item: Item): String =
        item.priceHistory.joinToString(" → ") { Fmt.zl(it.price) }
}

// ---------------------------------------------------------------- plan B: brak reklamy

/**
 * Awaryjne darmowe odblokowanie rozbudowanych danych na 24 h.
 * Wolno je zaproponowac WYLACZNIE, gdy reklama rewarded jest niedostepna
 * (Start.io i AdMob nie zwrocily reklamy - callback onUnavailable).
 * To nie jest nagroda za klikniecie reklamy ani zacheta do klikania reklam;
 * reklama z nagroda pozostaje glownym modelem odblokowania.
 */
object EmergencyUnlock {
    fun grant(currentUntil: Long, now: Long = System.currentTimeMillis()): Long =
        Unlock.grant(currentUntil, now)

    const val MESSAGE =
        "Reklamy chwilowo się nie ładują (nowa aplikacja może czekać na weryfikację " +
            "sieci reklamowych). Żebyś nie tracił dostępu do swoich funkcji, możesz " +
            "odblokować rozbudowane dane awaryjnie za darmo na 24 godziny.\n\n" +
            "Gdy reklamy zaczną działać, odblokowanie wróci do modelu: jedna reklama " +
            "z nagrodą = 24 godziny. Klasyczne dane działają zawsze za darmo."
}

// ------------------------------------------------- wsparcie twórcy (v1.3)

/**
 * Dobrowolne wsparcie rozwoju aplikacji reklamą z nagrodą (zakładka Więcej).
 * Zgodnie z polityką sieci reklamowych nagroda jest realna: po obejrzeniu
 * reklamy do końca użytkownik dostaje rozbudowane dane na 24 h, tak jak przy
 * standardowym odblokowaniu. Bez zachęty do klikania reklam (tylko
 * obejrzenie), bez obietnic pieniężnych; odmowa niczego nie blokuje.
 * Reklama niedostępna = tylko komunikat, BEZ awaryjnego darmowego
 * odblokowania (to wsparcie, nie odblokowanie; plan B zostaje przy
 * standardowych kartach odblokowania).
 */
object SupportAd {
    const val TITLE = "Wesprzyj twórcę — obejrzyj reklamę"
    const val DESCRIPTION =
        "Dobrowolne wsparcie rozwoju aplikacji: obejrzyj jedną reklamę " +
            "z nagrodą do końca. W podziękowaniu dostaniesz rozbudowane " +
            "dane na 24 godziny. Nie musisz klikać reklamy, a odmowa " +
            "niczego nie blokuje — klasyczne dane działają zawsze za darmo."
    const val THANKS =
        "Dziękujemy za wsparcie! Rozbudowane dane odblokowane na 24 godziny."
    const val UNAVAILABLE =
        "Reklama chwilowo niedostępna, spróbuj później. Dziękujemy za chęć " +
            "wsparcia — aplikacja działa dalej bez zmian, a rozbudowane dane " +
            "możesz odblokować z kart odblokowania."

    /** Nagroda za obejrzenie do końca: pełne 24 h, jak Unlock.grant. */
    fun grant(currentUntil: Long, now: Long = System.currentTimeMillis()): Long =
        Unlock.grant(currentUntil, now)
}

// ---------------------------------------------------------------- przypomnienie o kopii

object BackupReminder {
    const val INTERVAL_MS = 14L * 24 * 60 * 60 * 1000 // co 14 dni
    const val SNOOZE_MS = 7L * 24 * 60 * 60 * 1000

    fun isDue(itemCount: Int, lastBackupAt: Long, snoozedUntil: Long,
              now: Long = System.currentTimeMillis()): Boolean {
        if (itemCount <= 0) return false
        if (now < snoozedUntil) return false
        return lastBackupAt <= 0 || now - lastBackupAt >= INTERVAL_MS
    }
}

// ---------------------------------------------------------------- aktualizacja aplikacji

data class UpdateInfo(val versionCode: Int, val versionName: String,
                      val url: String, val notes: String)

object UpdateCheck {
    /** Parsuje plik wersji z GitHub Pages; null przy blednym pliku. */
    fun parse(text: String): UpdateInfo? = try {
        val root = MiniJson.parse(text) as? Map<*, *> ?: return null
        val code = (root["versionCode"] as? Number)?.toInt() ?: return null
        val url = (root["url"] as? String)?.take(500) ?: return null
        if (code <= 0 || !url.startsWith("https://")) null
        else UpdateInfo(
            versionCode = code,
            versionName = ((root["versionName"] as? String) ?: "").take(30),
            url = url,
            notes = ((root["notes"] as? String) ?: "").take(500)
        )
    } catch (e: Exception) {
        null
    }

    fun isNewer(info: UpdateInfo, currentVersionCode: Int): Boolean =
        info.versionCode > currentVersionCode
}

// ---------------------------------------------------------------- zalegajace z akcja

data class StaleAdvice(
    val suggestedPrice: Double,  // podpowiedziana cena po obnizce
    val discountPct: Double,     // o ile % wzgledem obecnej ceny
    val minPrice: Double,        // cena minimalna (koszty, zysk 0)
    val profitAtSuggested: Double,
    val atMinPrice: Boolean      // podpowiedz oparta o cene minimalna
)

object StaleAction {
    /**
     * Podpowiedz obnizki dla zalegajacego ogloszenia: >30 dni -20%, >14 dni -10%,
     * ale nigdy ponizej ceny minimalnej (koszty calkowite, zysk 0).
     * Jesli cena juz jest przy minimum, podpowiedz = cena minimalna.
     */
    fun advice(item: Item, now: Long = System.currentTimeMillis()): StaleAdvice {
        val days = item.daysListed(now)
        val basePct = when {
            days > 30 -> 20.0
            days > 14 -> 10.0
            else -> 0.0
        }
        val minPrice = max(0.0, item.totalCosts)
        val discounted = max(0.0, item.listPrice) * (1.0 - basePct / 100.0)
        val suggested = max(discounted, minPrice)
        val pct = if (item.listPrice > 0)
            max(0.0, (1.0 - suggested / item.listPrice) * 100.0) else 0.0
        return StaleAdvice(
            suggestedPrice = suggested,
            discountPct = pct,
            minPrice = minPrice,
            profitAtSuggested = suggested - item.totalCosts,
            atMinPrice = suggested <= minPrice + 0.005
        )
    }

    val refreshChecklist = listOf(
        "Nowe, jasne zdjęcie główne (światło dzienne, czyste tło)",
        "Tytuł z marką, rozmiarem i kolorem",
        "Wymiary i skład w opisie",
        "Wady opisane uczciwie i pokazane na zdjęciach",
        "Cena porównana z podobnymi ogłoszeniami",
        "Rozważ Podbicie na 3 dni albo zestaw z innymi rzeczami"
    )
}

// ---------------------------------------------------------------- DAC7 v2

data class Dac7Status(
    val yearCount: Int,
    val yearSumZl: Double,
    val eurRate: Double,
    val sumThresholdZl: Double,     // 2000 EUR przeliczone na zl
    val countFraction: Float,       // postep do 30 sprzedazy (0..1)
    val sumFraction: Float,         // postep do 2000 EUR (0..1)
    val countReached: Boolean,      // >= 30 sprzedazy
    val sumReached: Boolean,        // > 2000 EUR
    val quarterSumZl: Double        // suma sprzedazy w biezacym kwartale
) {
    val anyReached: Boolean get() = countReached || sumReached
}

object Dac7 {
    const val COUNT_THRESHOLD = 30
    const val SUM_THRESHOLD_EUR = 2000.0
    const val DEFAULT_EUR_RATE = 4.30
    // Dzialalnosc nierejestrowana 2026: limit przychodu naleznego na kwartal
    // (225% placy minimalnej 4806 zl) - wylacznie informacyjnie.
    const val UNREGISTERED_QUARTER_LIMIT_2026 = 10_813.50

    fun status(items: List<Item>, eurRate: Double,
               now: Long = System.currentTimeMillis()): Dac7Status {
        val rate = if (eurRate > 0 && !eurRate.isNaN() && !eurRate.isInfinite())
            eurRate else DEFAULT_EUR_RATE
        val calNow = Calendar.getInstance().apply { timeInMillis = now }
        val year = calNow.get(Calendar.YEAR)
        val quarter = calNow.get(Calendar.MONTH) / 3
        val sold = items.filter { it.isSold && it.soldAt > 0 }
        fun price(it: Item) = if (it.sellPrice > 0) it.sellPrice else it.listPrice
        val yearSold = sold.filter {
            Calendar.getInstance().apply { timeInMillis = it.soldAt }
                .get(Calendar.YEAR) == year
        }
        val quarterSold = yearSold.filter {
            Calendar.getInstance().apply { timeInMillis = it.soldAt }
                .get(Calendar.MONTH) / 3 == quarter
        }
        val sum = yearSold.sumOf { price(it) }
        val thresholdZl = SUM_THRESHOLD_EUR * rate
        return Dac7Status(
            yearCount = yearSold.size,
            yearSumZl = sum,
            eurRate = rate,
            sumThresholdZl = thresholdZl,
            countFraction = (yearSold.size.toFloat() / COUNT_THRESHOLD).coerceIn(0f, 1f),
            sumFraction = if (thresholdZl > 0)
                (sum / thresholdZl).toFloat().coerceIn(0f, 1f) else 0f,
            countReached = yearSold.size >= COUNT_THRESHOLD,
            sumReached = sum > thresholdZl,
            quarterSumZl = quarterSold.sumOf { price(it) }
        )
    }
}

// ---------------------------------------------------------------- import CSV

data class CsvPreview(
    val items: List<Item>,
    val skippedRows: Int,
    val mappedColumns: List<String>,
    val delimiter: Char
)

/**
 * Import rzeczy z arkusza (Excel / Google Sheets): wykrywa separator
 * (srednik / przecinek / tabulator), mapuje naglowki PL i EN, obsluguje
 * cudzyslowy i przecinek dziesietny. Walidacja jak przy imporcie JSON:
 * limit rozmiaru, liczby rzeczy i przycinanie pol.
 */
object CsvImport {
    private val HEADER_MAP = mapOf(
        "nazwa" to "name", "rzecz" to "name", "produkt" to "name", "name" to "name",
        "title" to "name", "tytul" to "name",
        "marka" to "brand", "brand" to "brand",
        "kategoria" to "category", "category" to "category",
        "rozmiar" to "size", "size" to "size",
        "stan" to "condition", "condition" to "condition",
        "kolor" to "color", "color" to "color", "colour" to "color",
        "status" to "status",
        "cena_zakupu" to "buyPrice", "zakup" to "buyPrice", "koszt_zakupu" to "buyPrice",
        "buy_price" to "buyPrice", "cost" to "buyPrice",
        "koszty" to "costs", "koszty_wlasne" to "costs", "costs" to "costs",
        "promocja" to "promotion", "podbicie" to "promotion", "promotion" to "promotion",
        "cena_wystawienia" to "listPrice", "cena" to "listPrice", "price" to "listPrice",
        "list_price" to "listPrice",
        "cena_sprzedazy" to "sellPrice", "sprzedaz" to "sellPrice",
        "sell_price" to "sellPrice", "sold_price" to "sellPrice",
        "data_wystawienia" to "listedAt", "listed_at" to "listedAt",
        "data_sprzedazy" to "soldAt", "sold_at" to "soldAt", "data" to "soldAt",
        "rozmiar_paczki" to "parcelSize", "paczka" to "parcelSize",
        "notatki" to "notes", "uwagi" to "notes", "notes" to "notes",
        "zrodlo_zakupu" to "source", "zrodlo" to "source", "source" to "source",
        "miejsce_przechowywania" to "storage", "miejsce" to "storage",
        "storage" to "storage", "lokalizacja" to "storage",
        "link_do_ogloszenia" to "listingUrl", "link" to "listingUrl", "url" to "listingUrl"
    )

    private fun normalizeHeader(h: String): String = h.trim().lowercase(Locale.ROOT)
        .replace('ą', 'a').replace('ć', 'c').replace('ę', 'e').replace('ł', 'l')
        .replace('ń', 'n').replace('ó', 'o').replace('ś', 's')
        .replace('ź', 'z').replace('ż', 'z')
        .replace(Regex("[^a-z0-9]+"), "_").trim('_')

    fun detectDelimiter(headerLine: String): Char {
        val counts = listOf(';', ',', '\t').associateWith { d -> headerLine.count { it == d } }
        return counts.maxByOrNull { it.value }?.key ?: ';'
    }

    /** Dzieli tekst CSV na wiersze komorek (cudzyslowy, "" jako ucieczka). */
    fun parseRows(text: String, delimiter: Char): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var inQuotes = false
        var i = 0
        val s = text.replace("\r\n", "\n").replace('\r', '\n')
        fun endCell() { row += cell.toString(); cell.clear() }
        fun endRow() { endCell(); rows += row; row = mutableListOf() }
        while (i < s.length) {
            val c = s[i]
            when {
                inQuotes && c == '"' && i + 1 < s.length && s[i + 1] == '"' -> {
                    cell.append('"'); i++
                }
                c == '"' -> inQuotes = !inQuotes
                !inQuotes && c == delimiter -> endCell()
                !inQuotes && c == '\n' -> endRow()
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows.filter { r -> r.any { it.isNotBlank() } }
    }

    fun parseDate(s: String): Long {
        val t = s.trim()
        if (t.isEmpty()) return 0
        for (pattern in listOf("dd.MM.yyyy", "yyyy-MM-dd", "dd/MM/yyyy", "dd-MM-yyyy")) {
            try {
                val f = SimpleDateFormat(pattern, Locale.US)
                f.isLenient = false
                return f.parse(t)?.time ?: 0
            } catch (e: Exception) { /* probuj nastepny format */ }
        }
        return 0
    }

    /** Parsuje caly plik; null, gdy brak naglowka z nazwa rzeczy albo plik za duzy. */
    fun parse(text: String, now: Long = System.currentTimeMillis()): CsvPreview? {
        if (text.length > 5_000_000) return null
        val clean = text.removePrefix("\uFEFF")
        val firstLine = clean.lineSequence().firstOrNull { it.isNotBlank() } ?: return null
        val delimiter = detectDelimiter(firstLine)
        val rows = parseRows(clean, delimiter)
        if (rows.size < 2) return null
        val headers = rows.first().map { normalizeHeader(it) }
        val fields = headers.map { HEADER_MAP[it] }
        if ("name" !in fields) return null
        val mapped = headers.zip(fields).filter { it.second != null }.map { it.first }
        val items = mutableListOf<Item>()
        var skipped = 0
        for ((rowIdx, row) in rows.drop(1).withIndex()) {
            if (items.size >= 10_000) { skipped++; continue }
            fun cell(field: String): String {
                val idx = fields.indexOf(field)
                return if (idx >= 0 && idx < row.size) row[idx].trim().take(500) else ""
            }
            val name = cell("name")
            if (name.isBlank()) { skipped++; continue }
            fun num(field: String): Double =
                Fmt.parse(cell(field)).coerceIn(-1_000_000.0, 1_000_000.0)
            val statusRaw = cell("status")
            val status = Status.ALL.firstOrNull {
                it.equals(statusRaw, ignoreCase = true)
            } ?: when (statusRaw.lowercase(Locale.ROOT)) {
                "wystawiona", "aktywne", "listed" -> Status.LISTED
                "sprzedane", "sold" -> Status.SOLD_SHIP
                "wysłane", "wyslane", "sent" -> Status.SENT
                "zakończone", "zakonczone", "done" -> Status.DONE
                else -> Status.PREPARE
            }
            val listedAt = parseDate(cell("listedAt"))
            val soldAt = parseDate(cell("soldAt"))
            items += Item(
                id = now + rowIdx,
                name = name,
                brand = cell("brand"),
                category = cell("category").ifBlank { "Inne" },
                size = cell("size"),
                condition = Conditions.ALL.firstOrNull {
                    it.equals(cell("condition"), ignoreCase = true)
                } ?: "Bardzo dobry",
                color = cell("color"),
                buyPrice = num("buyPrice"),
                costs = num("costs"),
                promotion = num("promotion"),
                listPrice = num("listPrice"),
                sellPrice = num("sellPrice"),
                status = status,
                addedAt = now,
                listedAt = if (listedAt > 0) listedAt
                    else if (status != Status.PREPARE) now else 0,
                soldAt = if (soldAt > 0) soldAt
                    else if (status == Status.SOLD_SHIP || status == Status.SENT ||
                        status == Status.DONE) now else 0,
                parcelSize = ParcelSizes.ALL.firstOrNull {
                    it.equals(cell("parcelSize"), ignoreCase = true)
                } ?: "Mała",
                notes = cell("notes"),
                source = cell("source"),
                storage = cell("storage"),
                listingUrl = cell("listingUrl").take(1000)
            )
        }
        return CsvPreview(items, skipped, mapped, delimiter)
    }
}

// ---------------------------------------------------------------- widzet wysylek

object ShipWidget {
    data class Summary(val todayCount: Int, val tomorrowCount: Int,
                       val overdueCount: Int, val firstNames: List<String>) {
        val total: Int get() = todayCount + tomorrowCount + overdueCount
    }

    /** Rzeczy do wysylki z terminem dzis/jutro (i po terminie) - dane widzetu. */
    fun summary(items: List<Item>, now: Long = System.currentTimeMillis()): Summary {
        val toShip = items.filter { it.status == Status.SOLD_SHIP }
            .sortedBy { ShipDeadline.deadline(it.soldAt) }
        var today = 0; var tomorrow = 0; var overdue = 0
        val names = mutableListOf<String>()
        for (item in toShip) {
            when (ShipDeadline.daysLeft(item.soldAt, now)) {
                0 -> { today++; names += item.name }
                1 -> { tomorrow++; names += item.name }
                else -> if (ShipDeadline.daysLeft(item.soldAt, now) < 0) {
                    overdue++; names += item.name
                }
            }
        }
        return Summary(today, tomorrow, overdue, names.take(3))
    }

    fun label(s: Summary): String = when {
        s.total == 0 -> "Brak paczek do nadania dziś i jutro"
        else -> buildString {
            if (s.overdueCount > 0) append("Po terminie: ${s.overdueCount}. ")
            if (s.todayCount > 0) append("Dziś: ${s.todayCount}. ")
            if (s.tomorrowCount > 0) append("Jutro: ${s.tomorrowCount}.")
        }.trim()
    }
}
