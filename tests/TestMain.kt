package pl.antoni.zyskflip

import java.util.Calendar
import kotlin.math.abs

/** Testy jednostkowe logiki ZyskFlip (JVM, bez Androida). Uruchamianie: tests/run-tests.sh */
var ok = 0
var fail = 0

fun check(name: String, cond: Boolean) {
    if (cond) { ok++; println("OK   $name") }
    else { fail++; println("FAIL $name") }
}

fun eq(name: String, actual: Double, expected: Double, eps: Double = 0.005) =
    check("$name (jest $actual, ma być $expected)", abs(actual - expected) <= eps)

fun date(y: Int, m: Int, d: Int): Long =
    Calendar.getInstance().apply {
        set(y, m - 1, d, 12, 0, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

fun main() {
    // --- kalkulator: sprzedający płaci 0 prowizji ---
    val base = CalcInput(buyPrice = 25.0, sellPrice = 69.0, washing = 2.0,
        packaging = 1.5, shipping = 11.99)
    val r = Calc.compute(base)
    eq("zysk na czysto 69-25-3,5", r.profit, 40.5)
    eq("koszty całkowite", r.totalCosts, 28.5)
    eq("marża %", r.marginPct!!, 40.5 / 69 * 100)
    eq("ROI %", r.roiPct!!, 162.0)
    eq("opłata kupującego 5% + 2,90", r.buyerFee, 69 * 0.05 + 2.90)
    eq("razem kupujący", r.buyerTotal, 69 + 69 * 0.05 + 2.90 + 11.99)
    check("werdykt dobry flip", r.verdict == "Dobry flip")

    // rzecz z własnej szafy: zakup 0
    val own = Calc.compute(CalcInput(buyPrice = 0.0, sellPrice = 45.0, packaging = 2.0))
    eq("zysk z własnej szafy", own.profit, 43.0)
    check("ROI null przy zakupie 0", own.roiPct == null)

    // promocja obniża zysk
    val promo = Calc.compute(base.copy(promotion = 4.99))
    eq("zysk po Podbiciu", promo.profit, 40.5 - 4.99)

    // przypadki brzegowe: zera, ujemne, prowizja >100%
    val zero = Calc.compute(CalcInput())
    eq("zera: zysk 0", zero.profit, 0.0)
    check("zera: marża null", zero.marginPct == null)
    eq("zera: opłata kupującego 0", zero.buyerFee, 0.0)
    val neg = Calc.compute(CalcInput(buyPrice = -10.0, sellPrice = -5.0, washing = -3.0))
    eq("ujemne wejścia przycięte do 0", neg.profit, 0.0)
    val feeBig = Calc.compute(CalcInput(sellPrice = 100.0, buyerFeePct = 250.0))
    eq("opłata % przycięta do 100%", feeBig.buyerFee, 100.0 + 2.90)
    check("brak NaN/Infinity w wyniku",
        listOf(r.profit, zero.profit, feeBig.buyerTotal).none { it.isNaN() || it.isInfinite() })

    // werdykty
    check("werdykt strata", Calc.verdict(-1.0, -10.0).startsWith("Strata"))
    check("werdykt słaby (mały zysk)", Calc.verdict(5.0, 50.0) == "Słaby zarobek")
    check("werdykt słaby (niska marża)", Calc.verdict(15.0, 10.0) == "Słaby zarobek")
    check("werdykt OK", Calc.verdict(20.0, 50.0) == "OK")
    check("werdykt dobry", Calc.verdict(50.0, 60.0) == "Dobry flip")

    // cena minimalna / maks. zakup
    eq("cena min. dla zysku 30", Calc.minPriceForProfit(base, 30.0), 58.5)
    eq("maks. zakup dla zysku 30 przy cenie 69", Calc.maxBuyPrice(base, 30.0), 69 - 3.5 - 30)
    eq("cena min. nieujemna", Calc.minPriceForProfit(CalcInput(), -50.0), 0.0)

    // negocjacje
    val (offer20, profit20) = Calc.profitAtOffer(base, 20.0)
    eq("oferta -20%", offer20, 55.2)
    eq("zysk przy ofercie -20%", profit20, 55.2 - 28.5)
    val (offer100, _) = Calc.profitAtOffer(base, 150.0)
    eq("oferta przycięta do 0", offer100, 0.0)
    eq("cena z zapasem +15%", Calc.listingWithBuffer(60.0, 15.0), 69.0)
    eq("cena z zapasem +10%", Calc.listingWithBuffer(60.0, 10.0), 66.0)

    // sugerowana cena wg stanu
    val (loNew, hiNew) = Calc.suggestedRange(200.0, "Nowy z metką")
    eq("nowa: dół widełek 60%", loNew, 120.0); eq("nowa: góra 80%", hiNew, 160.0)
    val (loVg, hiVg) = Calc.suggestedRange(200.0, "Bardzo dobry")
    eq("bardzo dobry: 40%", loVg, 80.0); eq("bardzo dobry: 60%", hiVg, 120.0)
    val (loGood, hiGood) = Calc.suggestedRange(200.0, "Dobry")
    eq("dobry: 20%", loGood, 40.0); eq("dobry: 40%", hiGood, 80.0)
    val (loSat, _) = Calc.suggestedRange(200.0, "Zadowalający")
    eq("zadowalający: 20%", loSat, 40.0)

    // obniżki
    val (np, npr) = Calc.afterDiscount(100.0, 30.0, 20.0)
    eq("obniżka -20%: cena", np, 80.0); eq("obniżka -20%: zysk", npr, 50.0)

    // --- formatowanie i parsowanie ---
    check("Fmt.zl", Fmt.zl(1234.5) == "1 234,50 zł")
    check("Fmt.zl ujemna", Fmt.zl(-5.0) == "-5,00 zł")
    check("Fmt.zl NaN -> 0", Fmt.zl(Double.NaN) == "0,00 zł")
    eq("parse przecinek", Fmt.parse("12,50"), 12.5)
    eq("parse kropka", Fmt.parse("12.50"), 12.5)
    eq("parse puste", Fmt.parse(""), 0.0)
    eq("parse śmieci", Fmt.parse("abc"), 0.0)
    eq("parse ze spacjami i zł", Fmt.parse(" 1 299 zł "), 1299.0)
    check("Fmt.pct", Fmt.pct(33.333) == "33,3%")

    // --- terminy wysyłki: 5 dni roboczych ---
    // 2026-12-12 to sobota; sprzedaż w piątek 2026-12-11 -> termin piątek 2026-12-18
    val fri = date(2026, 12, 11)
    check("termin: pt -> pt za tydzień (5 dni roboczych)",
        Fmt.dateStr(ShipDeadline.deadline(fri)) == "18.12.2026")
    // sprzedaż w poniedziałek 2026-12-14 -> termin poniedziałek 2026-12-21
    val mon = date(2026, 12, 14)
    check("termin: pon -> pon za tydzień",
        Fmt.dateStr(ShipDeadline.deadline(mon)) == "21.12.2026")
    // sprzedaż w środę 2026-12-16 -> termin środa 2026-12-23
    check("termin: śr -> śr za tydzień",
        Fmt.dateStr(ShipDeadline.deadline(date(2026, 12, 16))) == "23.12.2026")
    check("dni do terminu w dniu sprzedaży (pt)",
        ShipDeadline.daysLeft(fri, fri) == 7)
    check("po terminie = ujemne",
        ShipDeadline.daysLeft(fri, date(2026, 12, 20)) == -2)
    check("termin dla soldAt=0", ShipDeadline.deadline(0) == 0L)

    // --- rzeczy i statystyki ---
    val now = date(2026, 12, 12)
    val day = 86_400_000L
    val items = listOf(
        Item(name = "A", category = "Buty", buyPrice = 60.0, costs = 5.0, promotion = 4.99,
            listPrice = 149.0, sellPrice = 135.0, status = Status.SOLD_SHIP,
            listedAt = now - 10 * day, soldAt = now - 1 * day),
        Item(name = "B", category = "Ubrania damskie", buyPrice = 25.0, costs = 3.5,
            listPrice = 69.0, status = Status.LISTED, listedAt = now - 20 * day),
        Item(name = "C", category = "Buty", buyPrice = 10.0, listPrice = 50.0,
            sellPrice = 40.0, status = Status.DONE,
            listedAt = now - 40 * day, soldAt = date(2026, 11, 20)),
        Item(name = "D", category = "Inne", buyPrice = 0.0, costs = 2.0, listPrice = 45.0,
            status = Status.PREPARE)
    )
    eq("zysk rzeczy sprzedanej", items[0].profit, 135 - 69.99)
    eq("zysk przewidywany", items[1].profit, 69 - 28.5)
    check("zalegająca >14 dni", items[1].isStale14(now))
    check("nie zalegająca >30 dni", !items[1].isStale30(now))
    val stats = StatsCalc.compute(items, now)
    eq("zainwestowane (niesprzedane)", stats.invested, 28.5 + 2.0)
    eq("przewidywany zysk", stats.expectedProfit, 40.5 + 43.0)
    eq("zrealizowany zysk", stats.realizedProfit, (135 - 69.99) + 30.0)
    check("liczba sprzedanych", stats.soldCount == 2)
    check("do wysyłki", stats.toShipCount == 1)
    eq("śr. czas sprzedaży", stats.avgDaysToSell!!, (9.0 + (date(2026, 11, 20) - (now - 40 * day)) / day) / 2)
    check("najlepszy flip", stats.best?.name == "A")
    check("najsłabszy flip", stats.worst?.name == "C")
    check("zysk wg miesiąca: 2 miesiące", stats.profitByMonth.size == 2)
    check("licznik roczny: 2 transakcje", stats.yearSalesCount == 2)
    eq("licznik roczny: suma", stats.yearSalesSum, 175.0)
    eq("zysk w tym miesiącu", StatsCalc.profitThisMonth(items, now), 135 - 69.99)
    val emptyStats = StatsCalc.compute(emptyList(), now)
    check("puste statystyki bez crasha", emptyStats.soldCount == 0 && emptyStats.best == null)

    // --- generator ogłoszenia ---
    val listing = ListingInput(brand = "Zara", name = "Sukienka midi", size = "M",
        condition = "Bardzo dobry", color = "zielony", material = "100% wiskoza",
        dimensions = "długość 110 cm", flaws = "mała plamka przy dole",
        reason = "za mała", parcelSize = "Mała", category = "Ubrania damskie")
    val titles = ListingGen.titles(listing)
    check("3 tytuły", titles.size == 3)
    check("tytuł zawiera markę i rozmiar", titles[0].contains("Zara") && titles[0].contains("M"))
    val descStd = ListingGen.description(listing, premium = true)
    check("opis zawiera wady uczciwie", descStd.contains("Wady (uczciwie)") && descStd.contains("plamka"))
    check("opis zawiera rozmiar i stan", descStd.contains("Rozmiar: M") && descStd.contains("Bardzo dobry"))
    check("opis zachęca do zakupu przez Vinted", descStd.contains("przez Vinted"))
    val descShort = ListingGen.description(listing, premium = false)
    check("opis krótki krótszy od standard", descShort.length < descStd.length)
    val noFlaws = ListingGen.description(listing.copy(flaws = ""), premium = true)
    check("brak wad opisany wprost", noFlaws.contains("Bez wad"))
    check("pusty generator nie crashuje",
        ListingGen.titles(ListingInput()).isNotEmpty() &&
            ListingGen.description(ListingInput(), true).isNotBlank())
    check("checklista zdjęć ma metkę", ListingGen.photoChecklist.any { it.contains("Metka") })
    check("checklista wysyłki ma termin", ListingGen.shipChecklist.any { it.contains("5 dni") })

    // --- szablony odpowiedzi ---
    check("szablon niskiej oferty", ReplyTemplates.lowOffer("30 zł", "55 zł").contains("55 zł"))
    check("szablon zestawu", ReplyTemplates.bundleDiscount("10").contains("10%"))
    check("szablon wysyłki", ReplyTemplates.shippingInfo("dziś").contains("dziś"))
    check("szablon wymiarów", ReplyTemplates.sizeCondition("").isNotBlank())
    check("szablony bez płatności poza Vinted",
        listOf(ReplyTemplates.lowOffer("", ""), ReplyTemplates.bundleDiscount(""),
            ReplyTemplates.shippingInfo(""), ReplyTemplates.sizeCondition(""))
            .none { it.contains("BLIK", true) || it.contains("przelew", true) })

    // --- CSV / JSON ---
    val csv = Exporter.toCsv(items)
    check("CSV: nagłówek + 4 wiersze", csv.lines().size == 5)
    check("CSV: polskie kwoty z przecinkiem", csv.contains("135,00"))
    val tricky = listOf(Item(name = "Kurtka \"zimowa\"; ciepła\nnowa", brand = "X\\Y",
        notes = "uwaga: \"pilne\"", buyPrice = 10.5, status = Status.LISTED, listedAt = now))
    val encoded = BackupJson.encode(tricky + items)
    val decoded = BackupJson.decode(encoded)
    check("JSON round-trip: liczba rzeczy", decoded?.size == 5)
    check("JSON round-trip: trudna nazwa", decoded?.get(0)?.name == tricky[0].name)
    check("JSON round-trip: notatki", decoded?.get(0)?.notes == tricky[0].notes)
    eq("JSON round-trip: kwota", decoded?.get(0)?.buyPrice ?: -1.0, 10.5)
    check("JSON round-trip: status", decoded?.get(1)?.status == Status.SOLD_SHIP)
    check("JSON błędny plik -> null", BackupJson.decode("to nie json") == null)
    check("JSON pusty -> null", BackupJson.decode("") == null)
    check("JSON bez items -> null", BackupJson.decode("{\"a\":1}") == null)

    // --- odblokowanie rewarded (24 godziny) ---
    val t0 = date(2026, 12, 12)
    val hour = 3600_000L
    check("brak odblokowania na starcie", !Unlock.isUnlocked(0, t0))
    val until1 = Unlock.grant(0, t0)
    check("przyznanie: aktywne od razu", Unlock.isUnlocked(until1, t0))
    check("przyznanie: dokładnie 24 h", until1 - t0 == 24 * hour)
    check("aktywne po 23 h", Unlock.isUnlocked(until1, t0 + 23 * hour))
    check("wygasłe po 24 h", !Unlock.isUnlocked(until1, t0 + 24 * hour))
    check("etykieta na starcie 24 h 0 min",
        Unlock.remainingLabel(until1, t0).contains("24 h 0 min"))
    check("etykieta X h Y min",
        Unlock.remainingLabel(until1, t0 + 5 * hour + 30 * 60_000L).contains("18 h 30 min"))
    check("etykieta poniżej godziny",
        Unlock.remainingLabel(until1, t0 + 23 * hour + 30 * 60_000L).contains("30 min"))
    check("etykieta po wygaśnięciu",
        Unlock.remainingLabel(until1, t0 + 25 * hour).contains("zablokowane"))
    val until2 = Unlock.grant(until1, t0 + 20 * hour)
    check("kolejna reklama resetuje do pełnych 24 h", until2 == t0 + 44 * hour)
    val until3 = Unlock.grant(until1, t0 + 30 * hour)
    check("po wygaśnięciu liczy od teraz", until3 == t0 + 54 * hour)

    // podział funkcji free / rozbudowane
    check("kalkulator podstawowy za darmo", Features.canUse("kalkulator_podstawowy", 0, t0))
    check("magazyn za darmo bez limitu", Features.canUse("magazyn_bez_limitu", 0, t0))
    check("statystyki szczegółowe zablokowane bez odblokowania",
        !Features.canUse("statystyki_szczegolowe", 0, t0))
    check("eksport CSV zablokowany bez odblokowania",
        !Features.canUse("eksport_csv", 0, t0))
    check("rozbudowane dostępne po odblokowaniu",
        Features.canUse("statystyki_szczegolowe", until1, t0) &&
            Features.canUse("eksport_csv", until1, t0) &&
            Features.canUse("symulator_negocjacji", until1, t0))
    check("rozbudowane znów zablokowane po 24 h",
        !Features.canUse("statystyki_szczegolowe", until1, t0 + 24 * hour))
    check("klasyczne działają też po wygaśnięciu",
        Features.canUse("kalkulator_podstawowy", until1, t0 + 30 * day))

    // kalkulator zestawów
    eq("zestaw -10%", BundleCalc.totalAfterDiscount(listOf(45.0, 69.0, 30.0), 10.0), 129.6)
    eq("zestaw rabat przycięty", BundleCalc.totalAfterDiscount(listOf(100.0), 150.0), 0.0)
    eq("zestaw pusty", BundleCalc.totalAfterDiscount(emptyList(), 10.0), 0.0)

    // --- ocena oferty (v1.1) ---
    val mega = OfferEval.evaluate(offerPrice = 40.0, shopPrice = 200.0,
        condition = "Bardzo dobry", costs = 5.0)
    eq("ocena: widełki dół 40% sklepu", mega.suggestedLow, 80.0)
    eq("ocena: widełki góra 60% sklepu", mega.suggestedHigh, 120.0)
    eq("ocena: środek widełek", mega.suggestedMid, 100.0)
    eq("ocena: zysk z odsprzedaży", mega.profit, 55.0)
    eq("ocena: ROI", mega.roiPct ?: -1.0, 137.5)
    eq("ocena: rabat vs sklep", mega.discountPct ?: -1.0, 80.0)
    eq("ocena: maks. cena zakupu dla zysku 30", mega.maxBuyPrice, 65.0)
    check("ocena: werdykt Mega okazja", mega.verdict == "Mega okazja")
    val dobra = OfferEval.evaluate(60.0, 200.0, "Bardzo dobry", 5.0)
    check("ocena: werdykt Dobra cena", dobra.verdict == "Dobra cena")
    val slaba = OfferEval.evaluate(95.0, 200.0, "Bardzo dobry", 5.0)
    check("ocena: werdykt Słaby interes", slaba.verdict == "Słaby interes")
    val nowa = OfferEval.evaluate(50.0, 100.0, "Nowy z metką", 0.0)
    eq("ocena: nowa 60-80% środek", nowa.suggestedMid, 70.0)
    val pusta = OfferEval.evaluate(0.0, 0.0, "Dobry")
    check("ocena: brak danych -> prośba o ceny", pusta.verdict.contains("Wpisz"))
    check("ocena oferty za darmo", Features.canUse("ocena_oferty", 0, t0))
    check("przypomnienia za darmo", Features.canUse("przypomnienia_wysylki", 0, t0))

    // --- plan przypomnień wysyłki (v1.1) ---
    val soldFri = date(2026, 12, 11) // piątek
    val times = ReminderPlan.reminderTimes(soldFri, soldFri)
    check("przypomnienia: dwa czasy", times.size == 2)
    check("przypomnienia: rosnąco", times[0] < times[1])
    val dl = ShipDeadline.deadline(soldFri)
    val calDl = java.util.Calendar.getInstance().apply { timeInMillis = times[1] }
    val calDeadline = java.util.Calendar.getInstance().apply { timeInMillis = dl }
    check("przypomnienie w dniu terminu o 9:00",
        calDl.get(java.util.Calendar.DAY_OF_YEAR) == calDeadline.get(java.util.Calendar.DAY_OF_YEAR) &&
            calDl.get(java.util.Calendar.HOUR_OF_DAY) == 9)
    check("przypomnienia po terminie: pusto",
        ReminderPlan.reminderTimes(soldFri, dl + 2 * day).isEmpty())
    check("przypomnienia bez sprzedaży: pusto",
        ReminderPlan.reminderTimes(0, soldFri).isEmpty())

    // --- waterfall reklam: Start.io glownie, AdMob zapasowo (v1.1.1) ---
    check("waterfall: Start.io przed AdMob",
        AdWaterfall.order(true, true) ==
            listOf(AdWaterfall.Source.STARTIO, AdWaterfall.Source.ADMOB))
    check("waterfall: tylko Start.io",
        AdWaterfall.order(true, false) == listOf(AdWaterfall.Source.STARTIO))
    check("waterfall: tylko AdMob",
        AdWaterfall.order(false, true) == listOf(AdWaterfall.Source.ADMOB))
    check("waterfall: brak zrodel", AdWaterfall.order(false, false).isEmpty())

    // --- bramka nagrody: tylko po ukonczeniu, dokladnie raz ---
    val gate1 = RewardGate()
    check("nagroda po ukonczeniu reklamy", gate1.onVideoCompleted() && gate1.rewarded)
    check("nagroda nie przyznawana drugi raz", !gate1.onVideoCompleted())
    val gate2 = RewardGate()
    gate2.onClosedWithoutReward()
    check("zamkniecie przed koncem: brak nagrody",
        !gate2.rewarded && !gate2.onVideoCompleted() && !gate2.onSourceUnavailable())
    val gate3 = RewardGate()
    check("blad zrodla: mozna probowac nastepne", gate3.onSourceUnavailable())
    check("po bledzie nagroda z nastepnego zrodla", gate3.onVideoCompleted() && gate3.rewarded)

    // --- zgoda TCF na personalizacje (flaga pas dla Start.io) ---
    check("zgoda: cele 1/3/4 = personalizacja",
        AdConsent.personalizedFromTcf("1011000000", false))
    check("zgoda: brak celu 3 = brak personalizacji",
        !AdConsent.personalizedFromTcf("1001000000", false))
    check("zgoda: odmowa = brak personalizacji",
        !AdConsent.personalizedFromTcf("0000000000", false))
    check("zgoda: brak ciagu TCF = brak personalizacji",
        !AdConsent.personalizedFromTcf(null, false))
    check("zgoda: poza EOG niewymagana",
        AdConsent.personalizedFromTcf(null, true))

    // --- limity interstitiala: 1/5 min, 3/dzien ---
    val capT0 = 1_700_000_000_000L
    var cap = InterstitialCap.State()
    check("interstitial: pierwszy dozwolony",
        InterstitialCap.canShow(cap, capT0, "2026-12-12"))
    cap = InterstitialCap.recordShown(cap, capT0, "2026-12-12")
    check("interstitial: blokada przed 5 minutami",
        !InterstitialCap.canShow(cap, capT0 + 4 * 60_000L, "2026-12-12"))
    check("interstitial: dozwolony po 5 minutach",
        InterstitialCap.canShow(cap, capT0 + 5 * 60_000L, "2026-12-12"))
    cap = InterstitialCap.recordShown(cap, capT0 + 6 * 60_000L, "2026-12-12")
    cap = InterstitialCap.recordShown(cap, capT0 + 12 * 60_000L, "2026-12-12")
    check("interstitial: limit 3 dziennie",
        !InterstitialCap.canShow(cap, capT0 + 30 * 60_000L, "2026-12-12"))
    check("interstitial: nastepny dzien odblokowuje",
        InterstitialCap.canShow(cap, capT0 + 30 * 60_000L, "2026-12-13"))
    check("interstitial: wylaczony w konfiguracji",
        !InterstitialCap.canShow(InterstitialCap.State(), capT0, "2026-12-12",
            enabled = false))

    println()
    println("WYNIK: $ok OK / $fail FAIL")
    if (fail > 0) kotlin.system.exitProcess(1)
}
