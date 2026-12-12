package pl.antoni.zyskflip

import java.util.Calendar
import kotlin.math.max

/**
 * Logika v1.4 (czysta, bez Androida, testowana na JVM):
 * optymalizacje (alarmy, miniatury, paginacja, debounce, animacje),
 * darmowe funkcje (mini-DAC7, historia ceny, duplikowanie,
 * autouzupelnianie, sortowanie, statystyki podstawowe)
 * i rozbudowane (zrodlo zakupu, ocena oferty v2, cele/prognoza,
 * generator v2, plan akcji dla zalegajacych).
 *
 * Zasada podzialu bez zmian: nic, co bylo darmowe, nie staje sie
 * rozbudowane. Statystyki wg marki celowo NIE sa wdrozone
 * (decyzja Antoniego 2026-12-12).
 */

// ------------------------------------------------- O7: synchronizacja alarmow wysylki

/**
 * Plan alarmow przypomnien o terminie wysylki.
 * Alarmy istnieja wylacznie dla rzeczy "Sprzedane – do wysyłki"
 * przy wlaczony przypomnieniach. Kazda inna rzecz (Wyslane,
 * Zakonczone, usunieta, importowana) ma alarmy anulowane -
 * takze te zaplanowane wczesniej (previousIds z preferencji).
 */
object ReminderSync {
    /** Kod PendingIntent - ten sam wzor co w v1.2/v1.3, zeby anulowac stare alarmy. */
    fun requestCode(itemId: Long, index: Int): Int =
        ((itemId % 100000).toInt()) * 2 + index

    data class Plan(val scheduleIds: List<Long>, val cancelIds: List<Long>)

    fun plan(previousIds: Set<Long>, items: List<Item>, enabled: Boolean): Plan {
        val toShipIds = items.filter { it.status == Status.SOLD_SHIP }.map { it.id }
        val schedule = if (enabled) toShipIds else emptyList()
        val cancel = (previousIds + items.map { it.id })
            .filter { it !in schedule }.distinct()
        return Plan(scheduleIds = schedule, cancelIds = cancel)
    }
}

// ------------------------------------------------- O2/O8: miniatury i dekodowanie

object ThumbSpec {
    const val THUMB_MAX_PX = 320
    const val PHOTO_MAX_PX = 1024

    fun thumbFileName(photoFile: String): String =
        if (photoFile.isBlank()) "" else "thumb_$photoFile"

    /** inSampleSize (potega dwojki) tak, by dluzszy bok po dekodowaniu
     *  byl co najmniej maxPx, ale mozliwie blisko niego. */
    fun sampleSize(width: Int, height: Int, maxPx: Int): Int {
        if (width <= 0 || height <= 0 || maxPx <= 0) return 1
        var sample = 1
        while (max(width, height) / (sample * 2) >= maxPx) sample *= 2
        return sample
    }
}

// ------------------------------------------------- O3/O4/O5/O6: lista, debounce, animacje, zapis

object ListPaging {
    const val PAGE_SIZE = 50

    fun <T> page(list: List<T>, visibleCount: Int): List<T> =
        list.take(visibleCount.coerceAtLeast(0))

    fun hasMore(total: Int, visibleCount: Int): Boolean = total > visibleCount

    fun nextVisible(visibleCount: Int): Int = visibleCount + PAGE_SIZE
}

object UiPerf {
    const val SEARCH_DEBOUNCE_MS = 250L
    const val SAVE_DEBOUNCE_MS = 350L
    const val MAX_STAGGER_CARDS = 8
    const val WIDGET_UPDATE_MS = 6L * 60 * 60 * 1000 // co 6 h (O10)

    /** Ile kart ekranu animowac kaskadowo (reszta pojawia sie od razu). */
    fun staggerCount(childCount: Int): Int =
        childCount.coerceIn(0, MAX_STAGGER_CARDS)
}

// ------------------------------------------------- F1/F10: mini-DAC7 i statystyki podstawowe (darmowe)

data class BasicStats(
    val soldThisMonth: Int,
    val profitThisWeek: Double,
    val profitThisMonth: Double,
    val yearSalesCount: Int,   // mini-status DAC7: liczba sprzedazy w roku
    val yearSalesSum: Double   // mini-status DAC7: suma sprzedazy w roku (zl)
)

object BasicStatsCalc {
    /** Poczatek biezacego tygodnia (poniedzialek 00:00). */
    fun weekStart(now: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
        val dow = cal.get(Calendar.DAY_OF_WEEK) // 1=niedziela .. 7=sobota
        val sinceMonday = (dow + 5) % 7
        cal.add(Calendar.DAY_OF_YEAR, -sinceMonday)
        return cal.timeInMillis
    }

    fun compute(items: List<Item>, now: Long = System.currentTimeMillis()): BasicStats {
        val sold = items.filter { it.isSold && it.soldAt > 0 }
        val monthKey = Fmt.monthKey(now)
        val week = weekStart(now)
        val year = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR)
        val yearSold = sold.filter {
            Calendar.getInstance().apply { timeInMillis = it.soldAt }
                .get(Calendar.YEAR) == year
        }
        return BasicStats(
            soldThisMonth = sold.count { Fmt.monthKey(it.soldAt) == monthKey },
            profitThisWeek = sold.filter { it.soldAt >= week }.sumOf { it.profit },
            profitThisMonth = sold.filter { Fmt.monthKey(it.soldAt) == monthKey }
                .sumOf { it.profit },
            yearSalesCount = yearSold.size,
            yearSalesSum = yearSold.sumOf { if (it.sellPrice > 0) it.sellPrice else it.listPrice }
        )
    }

    /** Tekst mini-statusu DAC7 (darmowy): liczby + progi, bez szczegolow. */
    fun miniDac7Label(stats: BasicStats): String =
        "W tym roku: ${stats.yearSalesCount} sprzedaży, ok. ${Fmt.zl(stats.yearSalesSum)} " +
            "— progi raportowania DAC7 to 30 sprzedaży / 2000 EUR. " +
            "Szczegóły (paski progów, kurs EUR) znajdziesz w statystykach szczegółowych."
}

// ------------------------------------------------- F2: prosty podglad historii ceny (darmowy)

object PriceHistoryPreview {
    /** "80,00 zł → 65,00 zł → 60,00 zł" albo null, gdy brak historii. */
    fun label(item: Item): String? {
        if (item.priceHistory.isEmpty()) return null
        return item.priceHistory.joinToString(" → ") { Fmt.zl(it.price) }
    }

    fun lastChangeLabel(item: Item): String? {
        val last = item.priceHistory.lastOrNull() ?: return null
        if (item.priceHistory.size < 2) return null
        return "Ostatnia zmiana ceny: ${Fmt.dateStr(last.at)}"
    }
}

// ------------------------------------------------- F3: duplikowanie rzeczy (darmowe)

object ItemDuplicator {
    /**
     * Kopia rzeczy do ponownego wystawienia podobnej sztuki:
     * kategoria, marka, rozmiar, stan, kolor, ceny i koszty, zrodlo,
     * miejsce, paczka i notatki zostaja; status wraca do
     * "Do przygotowania", daty sprzedazy/wysylki i historia ceny
     * sa czyszczone, zdjecie i link NIE sa wspoldzielone
     * (usuniecie kopii nie moze skasowac zdjecia oryginalu).
     */
    fun duplicate(item: Item, newId: Long, now: Long = System.currentTimeMillis()): Item =
        Item(
            id = newId,
            name = item.name,
            brand = item.brand,
            category = item.category,
            size = item.size,
            condition = item.condition,
            color = item.color,
            buyPrice = item.buyPrice,
            costs = item.costs,
            promotion = 0.0,
            listPrice = item.listPrice,
            sellPrice = 0.0,
            status = Status.PREPARE,
            addedAt = now,
            listedAt = 0,
            soldAt = 0,
            sentAt = 0,
            parcelSize = item.parcelSize,
            notes = item.notes,
            sample = false,
            source = item.source,
            storage = item.storage,
            listingUrl = "",
            photoFile = "",
            priceHistory = mutableListOf(),
            photoData = ""
        )
}

// ------------------------------------------------- F4: autouzupelnianie z wlasnej historii (darmowe)

object AutoComplete {
    /** Podpowiedzi: unikalne, niepuste wartosci, najczestsze najpierw. */
    fun values(items: List<Item>, selector: (Item) -> String): List<String> {
        val counts = LinkedHashMap<String, Int>()
        for (item in items) {
            val v = selector(item).trim()
            if (v.isNotEmpty()) counts[v] = (counts[v] ?: 0) + 1
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }
                .thenBy { it.key.lowercase() })
            .map { it.key }
    }

    fun brands(items: List<Item>): List<String> = values(items) { it.brand }
    fun sources(items: List<Item>): List<String> = values(items) { it.source }
    fun storages(items: List<Item>): List<String> = values(items) { it.storage }
}

// ------------------------------------------------- F5: sortowanie listy rzeczy (darmowe)

object ItemSort {
    const val DEFAULT = "Domyślnie (status)"
    const val NEWEST = "Najnowsze"
    const val OLDEST = "Najstarsze (zalegające na górze)"
    const val PRICE_ASC = "Cena rosnąco"
    const val PRICE_DESC = "Cena malejąco"
    const val PROFIT_DESC = "Zysk malejąco"
    const val SHIP_DEADLINE = "Termin wysyłki"

    val ALL = listOf(DEFAULT, NEWEST, OLDEST, PRICE_ASC, PRICE_DESC,
        PROFIT_DESC, SHIP_DEADLINE)

    private fun effectivePrice(item: Item): Double =
        if (item.isSold && item.sellPrice > 0) item.sellPrice else item.listPrice

    fun sort(items: List<Item>, mode: String): List<Item> = when (mode) {
        NEWEST -> items.sortedByDescending { it.addedAt }
        OLDEST -> items.sortedWith(
            compareBy<Item> { if (it.listedAt > 0) it.listedAt else it.addedAt })
        PRICE_ASC -> items.sortedBy { effectivePrice(it) }
        PRICE_DESC -> items.sortedByDescending { effectivePrice(it) }
        PROFIT_DESC -> items.sortedByDescending { it.profit }
        SHIP_DEADLINE -> items.sortedWith(
            compareBy<Item> { if (it.status == Status.SOLD_SHIP) 0 else 1 }
                .thenBy { ShipDeadline.deadline(it.soldAt) }
                .thenByDescending { it.addedAt })
        else -> items.sortedWith(
            compareBy<Item> { Status.ALL.indexOf(it.status) }
                .thenByDescending { it.addedAt })
    }
}

// ------------------------------------------------- rozbudowane: statystyki wg zrodla zakupu

data class SourceStat(
    val source: String,
    val soldCount: Int,
    val unsoldCount: Int,
    val profit: Double,
    val avgProfit: Double,
    val avgDaysToSell: Double?,
    val sellThroughPct: Double? // sprzedane / wszystkie z tego zrodla
)

object SourceStats {
    const val UNKNOWN = "Nie podano źródła"

    /** Ranking zrodel zakupu wg zysku (tylko sprzedane licza sie do zysku).
     *  Bez statystyk wg marki - decyzja Antoniego. */
    fun ranking(items: List<Item>): List<SourceStat> {
        fun key(item: Item) = item.source.trim().ifBlank { UNKNOWN }
        return items.groupBy { key(it) }.map { (source, group) ->
            val sold = group.filter { it.isSold }
            val profit = sold.sumOf { it.profit }
            val durations = sold.filter { it.listedAt > 0 && it.soldAt >= it.listedAt }
                .map { (it.soldAt - it.listedAt) / 86_400_000.0 }
            SourceStat(
                source = source,
                soldCount = sold.size,
                unsoldCount = group.size - sold.size,
                profit = profit,
                avgProfit = if (sold.isEmpty()) 0.0 else profit / sold.size,
                avgDaysToSell = if (durations.isEmpty()) null else durations.average(),
                sellThroughPct = if (group.isEmpty()) null
                    else sold.size.toDouble() / group.size * 100.0
            )
        }.sortedWith(compareByDescending<SourceStat> { it.profit }
            .thenByDescending { it.soldCount }
            .thenBy { it.source.lowercase() })
    }
}

// ------------------------------------------------- rozbudowane: ocena oferty v2

data class OfferEvalV2Result(
    val marginTable: List<Pair<Double, Double>>, // marza % -> maks. cena zakupu
    val negotiationReserve: Double,              // rezerwa na negocjacje (zl)
    val maxBuyWithReserve: Double,               // maks. zakup z rezerwa i Podbiciem
    val verdict: String                          // Kup teraz / Negocjuj do X / Odpuść
)

object OfferEvalV2 {
    val MARGINS = listOf(25.0, 35.0, 45.0, 55.0)

    /** Maks. cena zakupu dla docelowej marzy (zysk / cena odsprzedazy). */
    fun maxBuyForMargin(resalePrice: Double, costs: Double, marginPct: Double): Double =
        max(0.0, max(0.0, resalePrice) * (1.0 - marginPct.coerceIn(0.0, 100.0) / 100.0)
            - max(0.0, costs))

    fun evaluate(
        offerPrice: Double,
        resalePrice: Double,      // zakladana cena odsprzedazy (srodek widelek)
        costs: Double = 0.0,
        targetProfit: Double = 30.0,
        negotiationReservePct: Double = 10.0,
        promotionCost: Double = 0.0
    ): OfferEvalV2Result {
        val resale = max(0.0, resalePrice)
        val own = max(0.0, costs)
        val reserve = resale * negotiationReservePct.coerceIn(0.0, 100.0) / 100.0
        val maxBuyTarget = max(0.0, resale - own - max(0.0, targetProfit))
        val maxBuyReserve = max(0.0, maxBuyTarget - reserve - max(0.0, promotionCost))
        val offer = max(0.0, offerPrice)
        val verdict = when {
            resale <= 0 || offer <= 0 -> "Wpisz cenę oferty i cenę sklepową"
            offer <= maxBuyReserve -> "Kup teraz — mieści się w cenie z rezerwą"
            offer <= maxBuyTarget ->
                "Negocjuj do ${Fmt.zl(maxBuyReserve)} (z rezerwą na negocjacje)"
            else -> "Odpuść — powyżej maks. ceny zakupu ${Fmt.zl(maxBuyTarget)}"
        }
        return OfferEvalV2Result(
            marginTable = MARGINS.map { it to maxBuyForMargin(resale, own, it) },
            negotiationReserve = reserve,
            maxBuyWithReserve = maxBuyReserve,
            verdict = verdict
        )
    }
}

// ------------------------------------------------- rozbudowane: cele i prognoza miesiaca

data class GoalProgress(
    val current: Double,
    val goal: Double,
    val fraction: Float,   // 0..1
    val remaining: Double, // ile brakuje (min. 0)
    val reached: Boolean
)

object Goals {
    fun progress(current: Double, goal: Double): GoalProgress {
        val g = max(0.0, goal)
        return GoalProgress(
            current = current,
            goal = g,
            fraction = if (g > 0) (current / g).toFloat().coerceIn(0f, 1f) else 0f,
            remaining = max(0.0, g - current),
            reached = g > 0 && current >= g
        )
    }
}

data class MonthForecast(
    val realized: Double,        // zysk zrealizowany w tym miesiacu
    val dayOfMonth: Int,
    val daysInMonth: Int,
    val pacePerDay: Double,      // sredni zysk dziennie do dzis
    val projected: Double,       // prognoza na koniec miesiaca (szacunek)
    val listedExpected: Double   // przewidywany zysk z wystawionych rzeczy
)

object Forecast {
    /**
     * Prognoza zysku miesiaca na podstawie tempa sprzedazy do dzis.
     * To szacunek, nie gwarancja - UI musi to mowic wprost.
     */
    fun monthProfit(items: List<Item>, now: Long = System.currentTimeMillis()): MonthForecast {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val days = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val realized = StatsCalc.profitThisMonth(items, now)
        val pace = if (day > 0) realized / day else 0.0
        val projected = if (realized > 0) pace * days else realized
        val listedExpected = items
            .filter { !it.isSold && it.listPrice > 0 }.sumOf { it.profit }
        return MonthForecast(realized, day, days, pace, projected, listedExpected)
    }
}

// ------------------------------------------------- rozbudowane: generator v2 (lekki)

object ListingGenV2 {
    const val TONE_SHORT = "Krótki"
    const val TONE_SALES = "Sprzedażowy"
    const val TONE_FACTUAL = "Rzeczowy"
    val TONES = listOf(TONE_SHORT, TONE_SALES, TONE_FACTUAL)

    /** Slowa kluczowe per kategoria - ogolne terminy wyszukiwania,
     *  bez twierdzen o cechach konkretnej rzeczy. */
    fun keywords(category: String): List<String> = when (category) {
        "Ubrania damskie" -> listOf("damskie", "szafa", "stylizacja", "na co dzień", "eleganckie")
        "Ubrania męskie" -> listOf("męskie", "casual", "na co dzień", "klasyczne")
        "Ubrania dziecięce" -> listOf("dziecięce", "dla dziecka", "wygodne", "na co dzień")
        "Buty" -> listOf("buty", "wygodne", "na co dzień", "sportowe")
        "Torby i plecaki" -> listOf("torba", "plecak", "pojemna", "na co dzień")
        "Akcesoria" -> listOf("akcesoria", "dodatek", "stylizacja")
        "Elektronika" -> listOf("elektronika", "sprawne", "gotowe do użycia")
        "Dom i ogród" -> listOf("dom", "wnętrze", "dekoracja", "praktyczne")
        "Książki i media" -> listOf("książka", "czytanie", "kolekcja")
        "Zabawki" -> listOf("zabawka", "dla dziecka", "zabawa")
        "Sport" -> listOf("sport", "trening", "aktywność", "wygodne")
        "Uroda" -> listOf("uroda", "pielęgnacja", "kosmetyki")
        else -> listOf("okazja", "szafa", "sprzedaż")
    }

    /** Podpowiedzi wymiarow do zmierzenia per kategoria. */
    fun dimensionHints(category: String): List<String> = when (category) {
        "Ubrania damskie", "Ubrania męskie", "Ubrania dziecięce" -> listOf(
            "długość całkowita", "szerokość pod pachami (2×)", "długość rękawa",
            "talia / biodra (jeśli dotyczy)")
        "Buty" -> listOf("długość wkładki (cm)", "wysokość cholewki / obcasa")
        "Torby i plecaki" -> listOf("szerokość × wysokość × głębokość",
            "długość paska / rączek")
        "Elektronika" -> listOf("wymiary urządzenia", "model i wersja",
            "co jest w zestawie")
        "Dom i ogród" -> listOf("wymiary (szer. × wys. × gł.)", "materiał")
        "Książki i media" -> listOf("format", "liczba stron", "wydanie / rok")
        else -> listOf("wymiary (szer. × wys.)", "waga (jeśli istotna)")
    }

    /**
     * Opis w wybranym tonie + slowa kluczowe + stala stopka sprzedawcy.
     * Podstawa darmowa (ListingGen) bez zmian; to wariant rozbudowany.
     */
    fun description(i: ListingInput, tone: String, footer: String): String {
        val base = when (tone) {
            TONE_SHORT -> {
                val title = ListingGen.titles(i).first()
                val facts = listOf(
                    i.brand.trim(), i.size.trim().takeIf { it.isNotEmpty() }
                        ?.let { "rozmiar $it" } ?: "",
                    i.condition.trim(), i.color.trim()
                ).filter { it.isNotEmpty() }.joinToString(", ")
                val flaws = if (i.flaws.isNotBlank())
                    "Wady: ${i.flaws.trim()} (zdjęcia)." else "Bez wad."
                "$title\n$facts. $flaws Wysyłka przez Vinted."
            }
            TONE_FACTUAL -> ListingGen.description(i, premium = false)
            else -> ListingGen.description(i, premium = true) // Sprzedażowy
        }
        val kw = keywords(i.category)
        val sb = StringBuilder(base.trim())
        if (kw.isNotEmpty()) {
            sb.append("\n\nSłowa kluczowe: ").append(kw.joinToString(", "))
        }
        val foot = footer.trim()
        if (foot.isNotEmpty()) sb.append("\n\n").append(foot)
        return sb.toString().trim()
    }
}

// ------------------------------------------------- rozbudowane: plan akcji dla zalegajacych

data class StalePlanEntry(
    val item: Item,
    val days: Int,
    val advice: StaleAdvice,
    val actions: List<String>
)

object StalePlan {
    /**
     * Zbiorczy plan dla zalegajacych (>14 dni): obniz / odswiez /
     * zestaw / Podbicie. Akcje reczne na Vinted, bez automatyzacji.
     * Podstawowe ostrzezenie o zalegajacych zostaje darmowe.
     */
    fun plan(items: List<Item>, now: Long = System.currentTimeMillis()): List<StalePlanEntry> =
        items.filter { it.isStale14(now) }
            .sortedByDescending { it.daysListed(now) }
            .map { item ->
                val advice = StaleAction.advice(item, now)
                val actions = mutableListOf<String>()
                if (advice.discountPct > 0.5) {
                    actions += "Obniż cenę do ${Fmt.zl(advice.suggestedPrice)} " +
                        "(-${Fmt.pct(advice.discountPct)}; szacowany zysk " +
                        "${Fmt.zl(advice.profitAtSuggested)})"
                } else {
                    actions += "Cena jest już przy minimum ${Fmt.zl(advice.minPrice)} " +
                        "— dalsza obniżka oznaczałaby stratę"
                }
                actions += "Odśwież ogłoszenie: nowe zdjęcie główne, tytuł " +
                    "z marką i rozmiarem, wymiary w opisie"
                actions += "Połącz w zestaw z innymi zalegającymi rzeczami " +
                    "i zaproponuj rabat na zestaw"
                actions += "Rozważ Podbicie na Vinted (płatne, koszt sprawdź " +
                    "w ogłoszeniu — policz, czy zysk nadal się opłaca)"
                StalePlanEntry(item, item.daysListed(now), advice, actions)
            }
}

// ------------------------------------------------- podzial funkcji v1.4 (dokumentacja w kodzie)

object FeaturesV14 {
    val FREE_NEW = listOf(
        "mini_status_dac7", "podglad_historii_ceny", "duplikowanie_rzeczy",
        "autouzupelnianie", "sortowanie_listy", "cofanie_usuniecia",
        "skroty_aplikacji", "statystyki_podstawowe"
    )
    val EXTENDED_NEW = listOf(
        "statystyki_wg_zrodla", "ocena_oferty_v2", "cele_i_prognoza",
        "generator_v2", "plan_akcji_zalegajacych"
    )
    /** Nigdy za reklame - bez wzgledu na wersje. */
    val NEVER_GATED = listOf(
        "kopia_zapasowa", "import_csv", "usuwanie_danych",
        "przypomnienia_wysylki", "widzet_wysylek",
        "kalkulator_podstawowy", "ocena_oferty", "magazyn_bez_limitu",
        "zdjecia_rzeczy", "ustawienia_prywatnosci"
    )
}
