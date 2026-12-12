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

    // --- v1.2: plan B na brak reklamy ---
    val emg = EmergencyUnlock.grant(0L, 1_000_000L)
    check("awaryjne odblokowanie na 24 h", emg == 1_000_000L + Unlock.DURATION_MS)
    check("awaryjne nie skraca aktywnego odblokowania",
        EmergencyUnlock.grant(emg + 1000, 1_000_000L) == emg + 1000)
    check("kopia zapasowa darmowa (poza paywallem)",
        Features.canUse("kopia_zapasowa", 0L, 1_000_000L))
    check("import CSV darmowy", Features.canUse("import_csv", 0L, 1_000_000L))
    check("eksport CSV nadal rozbudowany",
        !Features.canUse("eksport_csv", 0L, 1_000_000L))

    // --- v1.2: przypomnienie o kopii ---
    check("przypomnienie kopii: brak kopii i sa rzeczy",
        BackupReminder.isDue(3, 0L, 0L, 1_000_000L))
    check("przypomnienie kopii: brak rzeczy = brak przypomnienia",
        !BackupReminder.isDue(0, 0L, 0L, 1_000_000L))
    check("przypomnienie kopii: swieza kopia",
        !BackupReminder.isDue(3, 1_000_000L, 0L, 1_000_000L + 86_400_000L))
    check("przypomnienie kopii: po 14 dniach",
        BackupReminder.isDue(3, 1_000_000L, 0L, 1_000_000L + BackupReminder.INTERVAL_MS))
    check("przypomnienie kopii: odlozone (snooze)",
        !BackupReminder.isDue(3, 0L, 2_000_000L, 1_000_000L))

    // --- v1.2: sprawdzanie aktualizacji ---
    val upd = UpdateCheck.parse(
        "{\"versionCode\":5,\"versionName\":\"1.3\",\"url\":\"https://github.com/Papryka6235/zyskflip/releases/tag/v1.3\",\"notes\":\"Nowe funkcje\"}")
    check("aktualizacja: parsowanie version.json", upd != null && upd.versionCode == 5)
    check("aktualizacja: nowsza wersja wykryta", upd != null && UpdateCheck.isNewer(upd, 4))
    check("aktualizacja: ta sama wersja to nie aktualizacja",
        upd != null && !UpdateCheck.isNewer(upd, 5))
    check("aktualizacja: bledny JSON = null", UpdateCheck.parse("nie json") == null)
    check("aktualizacja: link http odrzucony",
        UpdateCheck.parse("{\"versionCode\":9,\"url\":\"http://example.com/x\"}") == null)

    // --- v1.2: pola rzeczy + historia ceny w kopii JSON, zgodnosc ze stara kopia ---
    val histItem = Item(id = 77, name = "Płaszcz", brand = "Zara", listPrice = 80.0,
        source = "lumpeks", storage = "pudełko 2", listingUrl = "https://www.vinted.pl/items/1",
        photoFile = "item_77.jpg")
    PriceHistory.record(histItem, 80.0, 1000L)
    PriceHistory.record(histItem, 80.0, 2000L)
    PriceHistory.record(histItem, 65.0, 3000L)
    check("historia ceny: bez dubli tej samej ceny", histItem.priceHistory.size == 2)
    check("historia ceny: etykieta", PriceHistory.label(histItem) == "80,00 zł → 65,00 zł")
    val enc2 = BackupJson.encode(listOf(histItem))
    val dec2 = BackupJson.decode(enc2)
    check("kopia v2: nowe pola zachowane", dec2 != null && dec2.size == 1 &&
        dec2[0].source == "lumpeks" && dec2[0].storage == "pudełko 2" &&
        dec2[0].listingUrl.contains("vinted.pl") && dec2[0].photoFile == "item_77.jpg" &&
        dec2[0].priceHistory.size == 2 && dec2[0].priceHistory[1].price == 65.0)
    val oldBackup = "{\"app\":\"ZyskFlip\",\"version\":1,\"items\":[{\"id\":5,\"name\":\"Stara rzecz\"," +
        "\"brand\":\"H&M\",\"category\":\"Inne\",\"size\":\"M\",\"condition\":\"Dobry\",\"color\":\"\"," +
        "\"buyPrice\":10.0,\"costs\":1.0,\"promotion\":0.0,\"listPrice\":30.0,\"sellPrice\":0.0," +
        "\"status\":\"Wystawione\",\"addedAt\":1000,\"listedAt\":2000,\"soldAt\":0,\"sentAt\":0," +
        "\"parcelSize\":\"Mała\",\"notes\":\"\",\"sample\":false}]}"
    val decOld = BackupJson.decode(oldBackup)
    check("stara kopia v1 importuje sie (migracja bez utraty)",
        decOld != null && decOld.size == 1 && decOld[0].name == "Stara rzecz" &&
            decOld[0].source == "" && decOld[0].priceHistory.isEmpty())
    val withPhoto = histItem.copy(photoData = "aGVsbG8=")
    check("kopia bez zdjec: brak photoData",
        !BackupJson.encode(listOf(withPhoto)).contains("photoData"))
    val decPhoto = BackupJson.decode(BackupJson.encode(listOf(withPhoto), includePhotos = true))
    check("kopia ze zdjeciami: photoData zachowane",
        decPhoto != null && decPhoto[0].photoData == "aGVsbG8=")

    // --- v1.2: import CSV (format PL: srednik, przecinek dziesietny) ---
    val csvPl = "nazwa;marka;cena_zakupu;cena_wystawienia;status;data_wystawienia;zrodlo_zakupu\n" +
        "\"Kurtka; zimowa\";Reserved;25,50;69,00;Wystawione;01.12.2026;lumpeks\n" +
        "Sneakersy;Adidas;60;149;Sprzedane – do wysyłki;;wyprzedaż\n" +
        ";Bez nazwy;10;20;Wystawione;;\n"
    val prev = CsvImport.parse(csvPl, now = date(2026, 12, 12))
    check("CSV PL: 2 rzeczy, 1 pominieta", prev != null && prev.items.size == 2 && prev.skippedRows == 1)
    check("CSV PL: srednik wykryty", prev != null && prev.delimiter == ';')
    check("CSV PL: cudzyslowy i srednik w nazwie",
        prev != null && prev.items[0].name == "Kurtka; zimowa")
    eq("CSV PL: przecinek dziesietny", prev!!.items[0].buyPrice, 25.50)
    check("CSV PL: data wystawienia", prev.items[0].listedAt == CsvImport.parseDate("01.12.2026"))
    check("CSV PL: zrodlo zakupu", prev.items[0].source == "lumpeks")
    check("CSV PL: status sprzedane", prev.items[1].status == Status.SOLD_SHIP)
    val csvEn = "name,brand,buy_price,price\nDress,Zara,10.5,40\n"
    val prevEn = CsvImport.parse(csvEn, now = date(2026, 12, 12))
    check("CSV EN: przecinek i naglowki EN",
        prevEn != null && prevEn.items.size == 1 && prevEn.items[0].listPrice == 40.0)
    check("CSV bez kolumny nazwy = null", CsvImport.parse("marka;cena\nZara;10\n") == null)
    check("CSV pusty = null", CsvImport.parse("") == null)
    val roundTrip = CsvImport.parse(Exporter.toCsv(listOf(histItem)), now = date(2026, 12, 12))
    check("CSV round-trip eksport->import",
        roundTrip != null && roundTrip.items.size == 1 && roundTrip.items[0].name == "Płaszcz" &&
            roundTrip.items[0].source == "lumpeks")

    // --- v1.2: zalegajace z akcja ---
    val staleNow = date(2026, 12, 12)
    val staleItem = Item(name = "Sukienka", buyPrice = 20.0, costs = 5.0, listPrice = 100.0,
        status = Status.LISTED, listedAt = staleNow - 40L * 86_400_000L)
    val adv = StaleAction.advice(staleItem, staleNow)
    eq("zalegajace >30 dni: podpowiedz -20%", adv.suggestedPrice, 80.0)
    eq("zalegajace: cena minimalna = koszty", adv.minPrice, 25.0)
    eq("zalegajace: zysk przy podpowiedzi", adv.profitAtSuggested, 55.0)
    val stale14 = staleItem.copy(listedAt = staleNow - 20L * 86_400_000L)
    eq("zalegajace >14 dni: podpowiedz -10%",
        StaleAction.advice(stale14, staleNow).suggestedPrice, 90.0)
    val nearMin = Item(name = "Bluza", buyPrice = 45.0, costs = 5.0, listPrice = 55.0,
        status = Status.LISTED, listedAt = staleNow - 40L * 86_400_000L)
    val advMin = StaleAction.advice(nearMin, staleNow)
    eq("zalegajace: nie ponizej ceny minimalnej", advMin.suggestedPrice, 50.0)
    check("zalegajace: flaga ceny minimalnej", advMin.atMinPrice)
    check("checklista odswiezenia niepusta", StaleAction.refreshChecklist.size >= 5)

    // --- v1.2: DAC7 v2 (oba progi) ---
    val dacNow = date(2026, 12, 12)
    val dacItems = (1..30).map {
        Item(name = "R$it", status = Status.DONE, sellPrice = 100.0, soldAt = date(2026, 6, 1))
    }
    val dac = Dac7.status(dacItems, 4.30, dacNow)
    check("DAC7: prog 30 sprzedazy osiagniety", dac.countReached && dac.yearCount == 30)
    eq("DAC7: suma roku", dac.yearSumZl, 3000.0)
    eq("DAC7: prog 2000 EUR w zl przy kursie 4,30", dac.sumThresholdZl, 8600.0)
    check("DAC7: prog sumy nieosiagniety przy 3000 zl", !dac.sumReached)
    val dacBig = Dac7.status(listOf(
        Item(name = "Droga", status = Status.DONE, sellPrice = 9000.0, soldAt = date(2026, 11, 1))
    ), 4.30, dacNow)
    check("DAC7: prog sumy osiagniety przy 9000 zl", dacBig.sumReached && dacBig.anyReached)
    val dacRate = Dac7.status(dacItems, 0.0, dacNow)
    eq("DAC7: bledny kurs = domyslny", dacRate.eurRate, Dac7.DEFAULT_EUR_RATE)
    val dacQuarter = Dac7.status(listOf(
        Item(name = "Q", status = Status.DONE, sellPrice = 500.0, soldAt = date(2026, 12, 1)),
        Item(name = "Old", status = Status.DONE, sellPrice = 700.0, soldAt = date(2026, 2, 1))
    ), 4.30, dacNow)
    eq("DAC7: suma biezacego kwartalu", dacQuarter.quarterSumZl, 500.0)
    eq("DAC7: limit dzialalnosci nierejestrowanej 2026",
        Dac7.UNREGISTERED_QUARTER_LIMIT_2026, 10813.50)

    // --- v1.2: widzet wysylek ---
    val shipNow = date(2026, 12, 14) // poniedzialek
    val shipItems = listOf(
        Item(name = "Dzis", status = Status.SOLD_SHIP, soldAt = date(2026, 12, 7)),
        Item(name = "Jutro", status = Status.SOLD_SHIP, soldAt = date(2026, 12, 8)),
        Item(name = "Pozniej", status = Status.SOLD_SHIP, soldAt = date(2026, 12, 11)),
        Item(name = "Wystawiona", status = Status.LISTED, listedAt = date(2026, 12, 1))
    )
    val shipSum = ShipWidget.summary(shipItems, shipNow)
    check("widzet: dzis/jutro policzone",
        shipSum.todayCount + shipSum.tomorrowCount + shipSum.overdueCount >= 1)
    check("widzet: etykieta niepusta", ShipWidget.label(shipSum).isNotBlank())
    check("widzet: brak paczek",
        ShipWidget.label(ShipWidget.summary(emptyList(), shipNow)).contains("Brak"))

    // --- v1.2.1: jeden przycisk dodawania (pusty stan vs regularny) ---
    check("przycisk: pusty magazyn tylko wielki w karcie",
        AddButtonVisibility.showEmptyStateAdd(0) &&
            !AddButtonVisibility.showRegularAdd(0))
    check("przycisk: jedna rzecz tylko gorny/szybki",
        !AddButtonVisibility.showEmptyStateAdd(1) &&
            AddButtonVisibility.showRegularAdd(1))
    check("przycisk: wiele rzeczy tylko gorny/szybki",
        !AddButtonVisibility.showEmptyStateAdd(25) &&
            AddButtonVisibility.showRegularAdd(25))
    check("przycisk: nigdy oba naraz",
        (0..5).none {
            AddButtonVisibility.showEmptyStateAdd(it) &&
                AddButtonVisibility.showRegularAdd(it)
        })

    // --- v1.3: wsparcie twórcy reklamą z realną nagrodą 24 h ---
    val supportNow = date(2026, 12, 12)
    check("wsparcie: nagroda to pelne 24 h",
        SupportAd.grant(0L, supportNow) == supportNow + Unlock.DURATION_MS)
    check("wsparcie: nie skraca aktywnego odblokowania",
        SupportAd.grant(supportNow + 48L * 3600_000, supportNow) ==
            supportNow + 48L * 3600_000)
    check("wsparcie: opis mowi o nagrodzie 24 h i dobrowolnosci",
        SupportAd.DESCRIPTION.contains("24 godziny") &&
            SupportAd.DESCRIPTION.contains("Dobrowolne"))
    check("wsparcie: brak zachety do klikania",
        SupportAd.DESCRIPTION.contains("Nie musisz klikać"))
    check("wsparcie: niedostepna reklama bez awaryjnego odblokowania",
        !SupportAd.UNAVAILABLE.contains("awaryjnie") &&
            SupportAd.UNAVAILABLE.contains("niedostępna"))

    // --- v1.4 O7: anulowanie alarmow po zmianie statusu / usunieciu ---
    val remItems = listOf(
        Item(id = 11, name = "Do wysylki", status = Status.SOLD_SHIP, soldAt = date(2026, 12, 10)),
        Item(id = 12, name = "Wyslana", status = Status.SENT, soldAt = date(2026, 12, 8)),
        Item(id = 13, name = "Zakonczona", status = Status.DONE, soldAt = date(2026, 12, 1)),
        Item(id = 14, name = "Wystawiona", status = Status.LISTED, listedAt = date(2026, 12, 1))
    )
    val remPlan = ReminderSync.plan(setOf(11L, 12L, 13L, 99L), remItems, enabled = true)
    check("O7: alarm tylko dla do wysylki", remPlan.scheduleIds == listOf(11L))
    check("O7: anulowanie wyslanej/zakonczonej/usunietej (99)",
        remPlan.cancelIds.containsAll(listOf(12L, 13L, 14L, 99L)) && 11L !in remPlan.cancelIds)
    val remOff = ReminderSync.plan(setOf(11L), remItems, enabled = false)
    check("O7: wylaczone przypomnienia anulują wszystkie",
        remOff.scheduleIds.isEmpty() && 11L in remOff.cancelIds)
    check("O7: kod alarmu zgodny ze starym wzorem",
        ReminderSync.requestCode(123456L, 1) == (123456 % 100000) * 2 + 1)

    // --- v1.4 O2/O8: miniatury i inSampleSize ---
    check("O2: nazwa miniatury", ThumbSpec.thumbFileName("item_1.jpg") == "thumb_item_1.jpg")
    check("O2: miniatura 320px", ThumbSpec.THUMB_MAX_PX == 320)
    check("O8: sample 8000x6000 do 1024", ThumbSpec.sampleSize(8000, 6000, 1024) == 4)
    check("O8: sample malego zdjecia = 1", ThumbSpec.sampleSize(800, 600, 1024) == 1)
    check("O8: sample do miniatury 320", ThumbSpec.sampleSize(1024, 768, 320) == 2)
    check("O8: sample blednych wymiarow = 1", ThumbSpec.sampleSize(0, 0, 320) == 1)

    // --- v1.4 O3/O4/O5/O6/O10: paginacja, debounce, animacje, widzet ---
    val hundred = (1..120).toList()
    check("O3: pierwsza strona 50", ListPaging.page(hundred, 50).size == 50)
    check("O3: jest wiecej", ListPaging.hasMore(120, 50) && !ListPaging.hasMore(50, 50))
    check("O3: nastepna strona +50", ListPaging.nextVisible(50) == 100)
    check("O4: debounce wyszukiwarki 250ms", UiPerf.SEARCH_DEBOUNCE_MS == 250L)
    check("O5: stagger maks. 8 kart",
        UiPerf.staggerCount(500) == 8 && UiPerf.staggerCount(3) == 3)
    check("O6: debounce zapisu dodatni", UiPerf.SAVE_DEBOUNCE_MS in 100..1000)
    check("O10: widzet co 6h", UiPerf.WIDGET_UPDATE_MS == 6L * 60 * 60 * 1000)

    // --- v1.4 F1/F10: mini-DAC7 i statystyki podstawowe (darmowe) ---
    val basicNow = date(2026, 12, 12) // sobota; tydzien od pon. 7.12
    val basicItems = listOf(
        Item(name = "A", status = Status.DONE, buyPrice = 10.0, sellPrice = 50.0,
            soldAt = date(2026, 12, 11)),
        Item(name = "B", status = Status.DONE, buyPrice = 10.0, sellPrice = 30.0,
            soldAt = date(2026, 12, 2)),
        Item(name = "C", status = Status.DONE, buyPrice = 10.0, sellPrice = 100.0,
            soldAt = date(2026, 3, 1)),
        Item(name = "D", status = Status.LISTED, listPrice = 80.0,
            listedAt = date(2026, 12, 10))
    )
    val basic = BasicStatsCalc.compute(basicItems, basicNow)
    check("F10: sprzedane w miesiacu", basic.soldThisMonth == 2)
    eq("F10: zysk tygodnia (tylko A)", basic.profitThisWeek, 40.0)
    eq("F10: zysk miesiaca", basic.profitThisMonth, 60.0)
    check("F1: mini-DAC7 liczba w roku", basic.yearSalesCount == 3)
    eq("F1: mini-DAC7 suma w roku", basic.yearSalesSum, 180.0)
    check("F1: etykieta mini-DAC7 z progami",
        BasicStatsCalc.miniDac7Label(basic).contains("30 sprzedaży") &&
            BasicStatsCalc.miniDac7Label(basic).contains("2000 EUR"))
    check("F1/F10: darmowe, nie rozbudowane",
        !Features.isExtended("mini_status_dac7") &&
            !Features.isExtended("statystyki_podstawowe"))

    // --- v1.4 F2: podglad historii ceny (darmowy) ---
    val histItem14 = Item(name = "H", listPrice = 60.0, priceHistory = mutableListOf(
        PriceChange(date(2026, 11, 1), 80.0), PriceChange(date(2026, 11, 20), 65.0),
        PriceChange(date(2026, 12, 5), 60.0)))
    check("F2: historia 80 -> 65 -> 60",
        PriceHistoryPreview.label(histItem14)!!.contains("80") &&
            PriceHistoryPreview.label(histItem14)!!.contains("60"))
    check("F2: data ostatniej zmiany",
        PriceHistoryPreview.lastChangeLabel(histItem14)!!.contains("05.12.2026"))
    check("F2: brak historii = null",
        PriceHistoryPreview.label(Item(name = "X")) == null)

    // --- v1.4 F3: duplikowanie rzeczy ---
    val orig = Item(id = 5, name = "Kurtka", brand = "Reserved", category = "Ubrania damskie",
        size = "M", buyPrice = 25.0, costs = 3.0, promotion = 4.99, listPrice = 69.0,
        sellPrice = 65.0, status = Status.DONE, listedAt = date(2026, 11, 1),
        soldAt = date(2026, 11, 20), source = "lumpeks", storage = "pudlo 2",
        listingUrl = "https://example.invalid/x", photoFile = "item_5.jpg", sample = true)
    val dup = ItemDuplicator.duplicate(orig, newId = 777, now = basicNow)
    check("F3: kopia zachowuje marke/kategorie/zrodlo/miejsce/koszty",
        dup.brand == "Reserved" && dup.category == "Ubrania damskie" &&
            dup.source == "lumpeks" && dup.storage == "pudlo 2" && dup.costs == 3.0)
    check("F3: kopia resetuje status/daty/sprzedaz/zdjecie/link",
        dup.status == Status.PREPARE && dup.soldAt == 0L && dup.sellPrice == 0.0 &&
            dup.photoFile.isEmpty() && dup.listingUrl.isEmpty() && !dup.sample &&
            dup.id == 777L && dup.priceHistory.isEmpty())

    // --- v1.4 F4: autouzupelnianie ---
    val acItems = listOf(
        Item(brand = "Zara", source = "lumpeks", storage = "pudlo 1"),
        Item(brand = "Zara", source = "wyprzedaz", storage = "pudlo 1"),
        Item(brand = "H&M", source = "lumpeks", storage = ""),
        Item(brand = " ", source = "", storage = "polka")
    )
    check("F4: marki najczestsze najpierw, bez pustych",
        AutoComplete.brands(acItems) == listOf("Zara", "H&M"))
    check("F4: zrodla i miejsca",
        AutoComplete.sources(acItems).first() == "lumpeks" &&
            AutoComplete.storages(acItems).first() == "pudlo 1")

    // --- v1.4 F5: sortowanie ---
    val sortItems = listOf(
        Item(id = 1, name = "stara droga", listPrice = 100.0, buyPrice = 90.0,
            status = Status.LISTED, addedAt = date(2026, 11, 1), listedAt = date(2026, 11, 2)),
        Item(id = 2, name = "nowa tania", listPrice = 30.0, buyPrice = 5.0,
            status = Status.LISTED, addedAt = date(2026, 12, 10), listedAt = date(2026, 12, 10)),
        Item(id = 3, name = "do wysylki", listPrice = 50.0, sellPrice = 50.0,
            status = Status.SOLD_SHIP, addedAt = date(2026, 12, 1),
            soldAt = date(2026, 12, 11))
    )
    check("F5: najnowsze", ItemSort.sort(sortItems, ItemSort.NEWEST).first().id == 2L)
    check("F5: najstarsze", ItemSort.sort(sortItems, ItemSort.OLDEST).first().id == 1L)
    check("F5: cena rosnaco", ItemSort.sort(sortItems, ItemSort.PRICE_ASC).first().id == 2L)
    check("F5: cena malejaco", ItemSort.sort(sortItems, ItemSort.PRICE_DESC).first().id == 1L)
    check("F5: zysk malejaco", ItemSort.sort(sortItems, ItemSort.PROFIT_DESC).first().id == 3L)
    check("F5: termin wysylki na gorze",
        ItemSort.sort(sortItems, ItemSort.SHIP_DEADLINE).first().id == 3L)
    check("F5: domyslne jak wczesniej (status)",
        ItemSort.sort(sortItems, ItemSort.DEFAULT).first().status == Status.LISTED)

    // --- v1.4 rozbudowane: statystyki wg zrodla (BEZ marek) ---
    val srcItems = listOf(
        Item(name = "1", brand = "Zara", source = "lumpeks", status = Status.DONE,
            buyPrice = 10.0, sellPrice = 50.0, listedAt = date(2026, 11, 1),
            soldAt = date(2026, 11, 11)),
        Item(name = "2", brand = "H&M", source = "lumpeks", status = Status.DONE,
            buyPrice = 20.0, sellPrice = 60.0, listedAt = date(2026, 11, 1),
            soldAt = date(2026, 11, 21)),
        Item(name = "3", brand = "Zara", source = "wyprzedaz", status = Status.DONE,
            buyPrice = 30.0, sellPrice = 40.0, soldAt = date(2026, 11, 15)),
        Item(name = "4", brand = "Zara", source = "lumpeks", status = Status.LISTED,
            listPrice = 70.0, listedAt = date(2026, 12, 1)),
        Item(name = "5", brand = "Nike", source = "", status = Status.DONE,
            buyPrice = 5.0, sellPrice = 25.0, soldAt = date(2026, 11, 15))
    )
    val ranking = SourceStats.ranking(srcItems)
    check("zrodlo: ranking wg zysku (lumpeks pierwszy)",
        ranking.first().source == "lumpeks")
    eq("zrodlo: zysk lumpeksu", ranking.first().profit, 80.0)
    eq("zrodlo: sredni zysk lumpeksu", ranking.first().avgProfit, 40.0)
    eq("zrodlo: sredni czas sprzedazy lumpeksu",
        ranking.first().avgDaysToSell!!, 15.0)
    check("zrodlo: sprzedane/niesprzedane lumpeksu",
        ranking.first().soldCount == 2 && ranking.first().unsoldCount == 1)
    check("zrodlo: puste zrodlo jako nie podano",
        ranking.any { it.source == SourceStats.UNKNOWN })
    check("zrodlo: rozbudowane, marki nie ma w funkcjach",
        Features.isExtended("statystyki_wg_zrodla") &&
            Features.EXTENDED.none { it.contains("mark") } &&
            Features.FREE.none { it.contains("mark") })

    // --- v1.4 rozbudowane: ocena oferty v2 ---
    eq("ocena v2: maks zakup marza 45% przy odsprzedazy 100 kosztach 5",
        OfferEvalV2.maxBuyForMargin(100.0, 5.0, 45.0), 50.0)
    val v2 = OfferEvalV2.evaluate(offerPrice = 40.0, resalePrice = 100.0,
        costs = 5.0, targetProfit = 30.0, negotiationReservePct = 10.0,
        promotionCost = 5.0)
    check("ocena v2: tabela marz 25/35/45/55",
        v2.marginTable.map { it.first } == listOf(25.0, 35.0, 45.0, 55.0))
    eq("ocena v2: rezerwa negocjacji 10% odsprzedazy", v2.negotiationReserve, 10.0)
    eq("ocena v2: maks zakup z rezerwa i Podbiciem", v2.maxBuyWithReserve, 50.0)
    check("ocena v2: kup teraz przy ofercie 40", v2.verdict.startsWith("Kup teraz"))
    val v2nego = OfferEvalV2.evaluate(60.0, 100.0, 5.0, 30.0, 10.0, 5.0)
    check("ocena v2: negocjuj do 50 przy ofercie 60",
        v2nego.verdict.startsWith("Negocjuj do") && v2nego.verdict.contains("50"))
    val v2no = OfferEvalV2.evaluate(90.0, 100.0, 5.0, 30.0, 10.0, 5.0)
    check("ocena v2: odpusc przy ofercie 90", v2no.verdict.startsWith("Odpuść"))
    check("ocena v2: rozbudowane, podstawa darmowa",
        Features.isExtended("ocena_oferty_v2") && !Features.isExtended("ocena_oferty"))

    // --- v1.4 rozbudowane: cele i prognoza ---
    val goal = Goals.progress(300.0, 500.0)
    check("cele: postep 60%", abs(goal.fraction - 0.6f) < 0.001f && !goal.reached)
    eq("cele: brakuje 200", goal.remaining, 200.0)
    check("cele: osiagniety", Goals.progress(600.0, 500.0).reached)
    check("cele: brak celu = brak postepu", Goals.progress(100.0, 0.0).fraction == 0f)
    val forecast = Forecast.monthProfit(basicItems, basicNow)
    eq("prognoza: zrealizowane w grudniu", forecast.realized, 60.0)
    check("prognoza: dzien/miesiac", forecast.dayOfMonth == 12 && forecast.daysInMonth == 31)
    eq("prognoza: tempo 5 zl/dzien", forecast.pacePerDay, 5.0)
    eq("prognoza: projekcja 155 zl", forecast.projected, 155.0)
    check("cele/prognoza: rozbudowane", Features.isExtended("cele_i_prognoza"))

    // --- v1.4 rozbudowane: generator v2 lekki ---
    val genInp = ListingInput(brand = "Zara", name = "Sukienka midi",
        category = "Ubrania damskie", size = "M", condition = "Bardzo dobry",
        color = "zielony", flaws = "", parcelSize = "Mała")
    val genSales = ListingGenV2.description(genInp, ListingGenV2.TONE_SALES,
        "Wysyłam w 24 h.")
    check("generator v2: stopka sprzedawcy", genSales.contains("Wysyłam w 24 h."))
    check("generator v2: slowa kluczowe kategorii",
        genSales.contains("Słowa kluczowe:") && genSales.contains("damskie"))
    val genShort = ListingGenV2.description(genInp, ListingGenV2.TONE_SHORT, "")
    check("generator v2: ton krotki krotszy od sprzedazowego",
        genShort.length < genSales.length)
    val genFactual = ListingGenV2.description(genInp, ListingGenV2.TONE_FACTUAL, "")
    check("generator v2: ton rzeczowy z faktami", genFactual.contains("Rozmiar: M"))
    check("generator v2: wymiary sukienki",
        ListingGenV2.dimensionHints("Ubrania damskie").any { it.contains("długość") })
    check("generator v2: wymiary butow = wkladka",
        ListingGenV2.dimensionHints("Buty").any { it.contains("wkładki") })
    check("generator v2: rozbudowane, podstawa darmowa",
        Features.isExtended("generator_v2") && !Features.isExtended("generator_podstawowy"))

    // --- v1.4 rozbudowane: plan akcji dla zalegajacych ---
    val staleNow14 = date(2026, 12, 12)
    val staleItems = listOf(
        Item(name = "Zalega 40d", status = Status.LISTED, listPrice = 100.0,
            buyPrice = 30.0, listedAt = date(2026, 11, 2)),
        Item(name = "Zalega 20d", status = Status.LISTED, listPrice = 50.0,
            buyPrice = 45.0, listedAt = date(2026, 11, 22)),
        Item(name = "Swieza", status = Status.LISTED, listPrice = 50.0,
            listedAt = date(2026, 12, 10)),
        Item(name = "Sprzedana", status = Status.DONE, listPrice = 50.0,
            listedAt = date(2026, 10, 1), soldAt = date(2026, 12, 1))
    )
    val stalePlan14 = StalePlan.plan(staleItems, staleNow14)
    check("plan zalegajacych: tylko zalegajace >14d, najstarsze pierwsze",
        stalePlan14.size == 2 && stalePlan14.first().item.name == "Zalega 40d")
    check("plan zalegajacych: akcje obniz/odswiez/zestaw/Podbicie",
        stalePlan14.first().actions.size == 4 &&
            stalePlan14.first().actions[0].startsWith("Obniż") &&
            stalePlan14.first().actions.any { it.contains("zestaw") } &&
            stalePlan14.first().actions.any { it.contains("Podbicie") })
    check("plan zalegajacych: nie ponizej kosztow",
        stalePlan14.all { it.advice.suggestedPrice >= it.item.totalCosts - 0.005 })
    check("plan zalegajacych: rozbudowane, ostrzezenie darmowe w kodzie",
        Features.isExtended("plan_akcji_zalegajacych"))

    // --- v1.4 zasady: nic darmowego nie stalo sie rozbudowane ---
    check("zasady: kopia/import/kasowanie nigdy za reklame",
        FeaturesV14.NEVER_GATED.all { !Features.isExtended(it) } &&
            !Features.isExtended("kopia_zapasowa") &&
            !Features.isExtended("import_csv"))
    check("zasady: terminy/widzet/kalkulator/ocena/magazyn/zdjecia darmowe",
        listOf("przypomnienia_wysylki", "widzet_wysylek", "kalkulator_podstawowy",
            "ocena_oferty", "magazyn_bez_limitu", "zdjecia_rzeczy")
            .all { !Features.isExtended(it) })
    check("zasady: nowe darmowe F1-F10 nie sa rozbudowane",
        FeaturesV14.FREE_NEW.all { !Features.isExtended(it) && it in Features.FREE })
    check("zasady: nowe rozbudowane sa w EXTENDED",
        FeaturesV14.EXTENDED_NEW.all { Features.isExtended(it) })

    println()
    println("WYNIK: $ok OK / $fail FAIL")
    if (fail > 0) kotlin.system.exitProcess(1)
}
