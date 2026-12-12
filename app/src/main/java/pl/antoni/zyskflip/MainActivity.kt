package pl.antoni.zyskflip

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max

/**
 * ZyskFlip v1.0 - pomocnik sprzedawcy Vinted (aplikacja nieoficjalna).
 * Offline, bez konta, bez logowania na Vinted, bez scrapingu i bez API Vinted.
 * Wszystkie dane uzytkownik wpisuje recznie; generator daje tekst do wklejenia.
 */
class MainActivity : Activity() {

    // paleta: ciemny granat + zielen pieniedzy + zloty akcent
    private val bg = Color.parseColor("#0A1930")
    private val surface = Color.parseColor("#12294D")
    private val surface2 = Color.parseColor("#18335E")
    private val textMain = Color.parseColor("#FFFFFF")
    private val textMuted = Color.parseColor("#A9BCD6")
    private val green = Color.parseColor("#22C55E")
    private val greenDark = Color.parseColor("#15803D")
    private val gold = Color.parseColor("#F5B301")
    private val red = Color.parseColor("#F87171")
    private val line = Color.parseColor("#24406E")

    private lateinit var content: FrameLayout
    private lateinit var navBar: LinearLayout
    private var tab = 0 // 0 Pulpit, 1 Kalkulator, 2 Rzeczy, 3 Ogloszenie, 4 Wiecej
    private var subScreen: String? = null // "statystyki", "szablony", "prywatnosc", "formularz"
    private var editingItem: Item? = null
    private var items: MutableList<Item> = mutableListOf()
    private var searchQuery = ""
    private var statusFilter: String? = null

    private val prefs by lazy { getSharedPreferences("zyskflip", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadItems()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }
        content = FrameLayout(this)
        navBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#0D2142"))
            setPadding(0, dp(6), 0, dp(8))
        }
        root.addView(content, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(navBar, LinearLayout.LayoutParams(-1, -2))
        // targetSdk 36: edge-to-edge - odsuwamy tresc od paskow systemowych
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, 0)
            navBar.setPadding(0, dp(6), 0, dp(8) + bars.bottom)
            insets
        }
        setContentView(root)
        showTab(0)
    }

    // ------------------------------------------------------------ nawigacja

    private fun showTab(t: Int) {
        tab = t
        subScreen = null
        editingItem = null
        render()
    }

    private fun render() {
        buildNav()
        content.removeAllViews()
        val screen: View = when {
            subScreen == "formularz" -> itemFormScreen()
            subScreen == "statystyki" -> statsScreen()
            subScreen == "szablony" -> templatesScreen()
            subScreen == "prywatnosc" -> privacyScreen()
            tab == 0 -> dashboardScreen()
            tab == 1 -> calculatorScreen()
            tab == 2 -> itemsScreen()
            tab == 3 -> generatorScreen()
            else -> moreScreen()
        }
        content.addView(screen, FrameLayout.LayoutParams(-1, -1))
    }

    private fun buildNav() {
        navBar.removeAllViews()
        val labels = listOf("Pulpit", "Kalkulator", "Rzeczy", "Ogłoszenie", "Więcej")
        val icons = listOf("⌂", "🧮", "▦", "✎", "☰")
        labels.forEachIndexed { idx, label ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(0, dp(4), 0, dp(2))
                isClickable = true
                setOnClickListener { showTab(idx) }
            }
            val active = tab == idx && subScreen == null
            col.addView(tv(icons[idx], 19f, if (active) gold else textMuted, bold = active).apply {
                gravity = Gravity.CENTER
            })
            col.addView(tv(label, 11f, if (active) textMain else textMuted, bold = active).apply {
                gravity = Gravity.CENTER
            })
            navBar.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (subScreen != null) {
            subScreen = null
            editingItem = null
            render()
        } else if (tab != 0) {
            showTab(0)
        } else {
            @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    // ------------------------------------------------------------ pomocnicze UI

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun tv(text: String, size: Float = 15f, color: Int = textMain, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(typeface, Typeface.BOLD)
            setLineSpacing(0f, 1.15f)
        }

    private fun rounded(color: Int, radius: Int = 16, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(color)
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, 16, line)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
    }

    private fun screenScroll(build: LinearLayout.() -> Unit): ScrollView {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(24))
        }
        col.build()
        return ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            addView(col, ViewGroup.LayoutParams(-1, -2))
        }
    }

    private fun header(col: LinearLayout, title: String, subtitle: String? = null) {
        col.addView(tv(title, 26f, textMain, bold = true))
        if (subtitle != null) {
            col.addView(tv(subtitle, 14f, textMuted).apply {
                setPadding(0, dp(4), 0, dp(14))
            })
        } else {
            col.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(12))
            })
        }
    }

    private fun sectionTitle(col: LinearLayout, text: String) {
        col.addView(tv(text, 17f, gold, bold = true).apply {
            setPadding(0, dp(10), 0, dp(8))
        })
    }

    private fun btn(text: String, primary: Boolean = true, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 15f
            setTextColor(if (primary) Color.WHITE else textMain)
            background = rounded(if (primary) greenDark else surface2, 14, if (primary) null else line)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            stateListAnimator = null
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }

    private fun smallBtn(text: String, onClick: () -> Unit): Button =
        Button(this).apply {
            this.text = text
            isAllCaps = false
            textSize = 13f
            setTextColor(textMain)
            background = rounded(surface2, 12, line)
            setPadding(dp(10), dp(6), dp(10), dp(6))
            stateListAnimator = null
            minHeight = 0
            minimumHeight = 0
            setOnClickListener { onClick() }
        }

    private fun input(
        hint: String, initial: String = "", numeric: Boolean = false, multiline: Boolean = false
    ): EditText = EditText(this).apply {
        this.hint = hint
        setText(initial)
        setHintTextColor(Color.parseColor("#6E84A6"))
        setTextColor(textMain)
        textSize = 16f
        background = rounded(surface2, 12, line)
        setPadding(dp(12), dp(10), dp(12), dp(10))
        inputType = when {
            multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            numeric -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            else -> InputType.TYPE_CLASS_TEXT
        }
        if (multiline) { minLines = 3; gravity = Gravity.TOP }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun labeled(col: LinearLayout, label: String, field: View) {
        col.addView(tv(label, 13f, textMuted, bold = true).apply {
            setPadding(0, dp(4), 0, dp(4))
        })
        col.addView(field)
    }

    private fun spinner(options: List<String>, selected: String): Spinner {
        val sp = Spinner(this)
        val adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_spinner_item, options
        ) {
            override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(pos, convertView, parent) as TextView
                v.setTextColor(textMain); v.textSize = 16f
                v.setPadding(dp(12), dp(10), dp(12), dp(10))
                return v
            }
            override fun getDropDownView(pos: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(pos, convertView, parent) as TextView
                v.setTextColor(Color.parseColor("#0A1930")); v.textSize = 16f
                v.setPadding(dp(12), dp(12), dp(12), dp(12))
                return v
            }
        }
        sp.adapter = adapter
        val idx = options.indexOf(selected)
        if (idx >= 0) sp.setSelection(idx)
        sp.background = rounded(surface2, 12, line)
        sp.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        return sp
    }

    private fun row(vararg views: View, weights: List<Float>? = null): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        views.forEachIndexed { i, v ->
            val w = weights?.getOrNull(i) ?: 1f
            r.addView(v, LinearLayout.LayoutParams(0, -2, w).apply {
                if (i > 0) leftMargin = dp(8)
            })
        }
        r.layoutParams = LinearLayout.LayoutParams(-1, -2)
        return r
    }

    private fun statBox(label: String, value: String, valueColor: Int = textMain): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, 16, line)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        box.addView(tv(label, 12f, textMuted, bold = true))
        box.addView(tv(value, 20f, valueColor, bold = true).apply { setPadding(0, dp(4), 0, 0) })
        return box
    }

    private fun profitColor(v: Double): Int = when {
        v > 0 -> green
        v < 0 -> red
        else -> textMain
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun copyText(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        toast("Skopiowano")
    }

    private fun shareText(text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "Udostępnij"))
    }

    // ------------------------------------------------------------ odblokowanie rewarded

    private var unlockUntil: Long
        get() = prefs.getLong("unlock_until", 0L)
        set(v) = prefs.edit().putLong("unlock_until", v).apply()

    private fun isUnlocked(): Boolean = Unlock.isUnlocked(unlockUntil)

    /** Swiadome tapniecie uzytkownika: reklama z nagroda, nagroda 24 h
     *  tylko po obejrzeniu do konca. Brak reklamy = komunikat, bez nagrody. */
    private fun requestUnlock() {
        toast("Ładowanie reklamy…")
        AdsConfig.provider.show(this,
            onReward = {
                unlockUntil = Unlock.grant(unlockUntil)
                toast("Rozbudowane dane odblokowane na 24 godziny")
                render()
            },
            onUnavailable = {
                AlertDialog.Builder(this)
                    .setTitle("Reklama chwilowo niedostępna")
                    .setMessage(
                        "Nie udało się załadować reklamy (brak internetu albo reklamy " +
                            "jeszcze się nie wypełniają — nowa aplikacja może potrzebować " +
                            "weryfikacji app-ads.txt).\n\n" +
                            "Klasyczne dane działają dalej za darmo. Spróbuj ponownie później."
                    )
                    .setPositiveButton("OK", null)
                    .show()
            })
    }

    /** Karta zablokowanej sekcji: zajawka + przycisk z jasnym opisem nagrody. */
    private fun unlockCard(title: String, preview: String): LinearLayout {
        val c = card()
        c.addView(tv("🔒 $title", 17f, textMain, bold = true))
        c.addView(tv(preview, 14f, textMuted).apply { setPadding(0, dp(6), 0, dp(12)) })
        c.addView(btn("Obejrzyj reklamę i odblokuj rozbudowane dane na 24 godziny") { requestUnlock() })
        c.addView(tv(
            "Jedna reklama z nagrodą odblokowuje wszystkie rozbudowane dane na 24 godziny. " +
                "Klasyczne dane działają zawsze za darmo, a Twoje rzeczy nigdy nie znikają.",
            12f, textMuted
        ))
        return c
    }

    /** Pasek statusu odblokowania (widoczny, gdy aktywne). */
    private fun unlockStatusCard(): LinearLayout? {
        if (!isUnlocked()) return null
        val c = card()
        c.background = rounded(Color.parseColor("#123524"), 16, greenDark)
        c.addView(tv("✓ " + Unlock.remainingLabel(unlockUntil), 15f, green, bold = true))
        return c
    }

    // ------------------------------------------------------------ dane

    private fun loadItems() {
        val raw = prefs.getString("items", null)
        items = if (raw.isNullOrBlank()) mutableListOf()
        else (BackupJson.decode(raw)?.toMutableList() ?: mutableListOf())
    }

    private fun saveItems() {
        prefs.edit().putString("items", BackupJson.encode(items)).apply()
    }

    private fun sampleItems(): List<Item> {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        return listOf(
            Item(
                name = "Kurtka jeansowa (przykład)", brand = "Reserved",
                category = "Ubrania damskie", size = "M", condition = "Bardzo dobry",
                color = "niebieski", buyPrice = 25.0, costs = 3.0, listPrice = 69.0,
                status = Status.LISTED, addedAt = now - 20 * day, listedAt = now - 18 * day,
                notes = "Przykładowe dane — możesz je usunąć.", sample = true
            ),
            Item(
                name = "Sneakersy (przykład)", brand = "Adidas",
                category = "Buty", size = "42", condition = "Dobry",
                color = "biały", buyPrice = 60.0, costs = 5.0, promotion = 4.99,
                listPrice = 149.0, sellPrice = 135.0, status = Status.SOLD_SHIP,
                addedAt = now - 12 * day, listedAt = now - 10 * day, soldAt = now - 1 * day,
                sample = true
            ),
            Item(
                name = "Sukienka letnia (przykład)", brand = "H&M",
                category = "Ubrania damskie", size = "S", condition = "Nowy bez metki",
                color = "czerwony", buyPrice = 0.0, costs = 2.0, listPrice = 45.0,
                status = Status.PREPARE, addedAt = now - 2 * day, sample = true
            )
        )
    }

    // ------------------------------------------------------------ Pulpit

    private fun dashboardScreen(): View = screenScroll {
        header(this, "ZyskFlip", "Pomocnik sprzedawcy Vinted • aplikacja nieoficjalna")
        unlockStatusCard()?.let { addView(it) }
        if (items.isEmpty()) {
            val c = card()
            c.addView(tv("Zacznij zarabiać na szafie", 19f, textMain, bold = true))
            c.addView(tv(
                "Dodaj pierwszą rzecz albo policz zysk w kalkulatorze. " +
                    "Na Vinted sprzedający nie płaci prowizji — dostajesz 100% swojej ceny.",
                14f, textMuted
            ).apply { setPadding(0, dp(6), 0, dp(12)) })
            c.addView(btn("＋ Dodaj rzecz") { editingItem = null; subScreen = "formularz"; render() })
            c.addView(btn("Wczytaj przykładowe dane", primary = false) {
                items.addAll(sampleItems()); saveItems(); render()
                toast("Wczytano przykładowe dane (oznaczone, możesz je usunąć)")
            })
            addView(c)
        } else {
            val stats = StatsCalc.compute(items)
            val monthProfit = StatsCalc.profitThisMonth(items)
            addView(row(
                statBox("ZYSK W TYM MIESIĄCU", Fmt.zl(monthProfit), profitColor(monthProfit)),
                statBox("ZYSK ZREALIZOWANY", Fmt.zl(stats.realizedProfit), profitColor(stats.realizedProfit))
            ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(12) })
            addView(row(
                statBox("WYSTAWIONE", stats.listedCount.toString()),
                statBox("DO WYSYŁKI", stats.toShipCount.toString(),
                    if (stats.toShipCount > 0) gold else textMain)
            ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(12) })
            addView(row(
                statBox("ZAINWESTOWANE", Fmt.zl(stats.invested)),
                statBox("PRZEWIDYWANY ZYSK", Fmt.zl(stats.expectedProfit), profitColor(stats.expectedProfit))
            ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(4) })

            val toShip = items.filter { it.status == Status.SOLD_SHIP }
                .sortedBy { ShipDeadline.deadline(it.soldAt) }
            if (toShip.isNotEmpty()) {
                sectionTitle(this, "Do wysyłki — pilnuj terminu")
                for (item in toShip) addView(itemCard(item))
            }
            val stale = items.filter { it.isStale14() }.sortedByDescending { it.daysListed() }
            if (stale.isNotEmpty()) {
                sectionTitle(this, "Zalegające ogłoszenia")
                addView(tv(
                    "Wystawione ponad 14 dni. Rozważ obniżkę ceny albo Podbicie.",
                    13f, textMuted
                ).apply { setPadding(0, 0, 0, dp(10)) })
                for (item in stale.take(5)) addView(itemCard(item))
            }
            sectionTitle(this, "Szybkie akcje")
            addView(btn("🧮 Policz zysk ze sprzedaży") { showTab(1) })
            addView(btn("＋ Dodaj rzecz", primary = false) {
                editingItem = null; subScreen = "formularz"; render()
            })
            addView(btn("✎ Wygeneruj ogłoszenie", primary = false) { showTab(3) })
        }
    }

    // ------------------------------------------------------------ Kalkulator

    private fun calcField(key: String, hint: String): EditText {
        val saved = prefs.getString("calc_$key", "") ?: ""
        val f = input(hint, saved, numeric = true)
        f.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                prefs.edit().putString("calc_$key", s?.toString() ?: "").apply()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        return f
    }

    private fun calculatorScreen(): View = screenScroll {
        header(this, "Kalkulator zysku",
            "Sprzedający na Vinted płaci 0 zł prowizji. Kupujący płaci opłatę Vinted i wysyłkę.")

        val buyF = calcField("buy", "np. 25 (0 = rzecz z własnej szafy)")
        val sellF = calcField("sell", "np. 69")
        val washF = calcField("wash", "np. 2")
        val repairF = calcField("repair", "np. 0")
        val packF = calcField("pack", "np. 1,50")
        val travelF = calcField("travel", "np. 0")
        val promoF = calcField("promo", "np. 4,99 (opcjonalnie)")
        val shipF = calcField("ship", "np. 11,99")
        val feePctF = input("5", prefs.getString("calc_feepct", "5") ?: "5", numeric = true)
        val feeFixedF = input("2,90", prefs.getString("calc_feefixed", "2,90") ?: "2,90", numeric = true)
        val targetF = calcField("target", "np. 30")
        val shopF = calcField("shop", "np. 199")
        val condSp = spinner(Conditions.ALL, "Bardzo dobry")
        val wantF = calcField("want", "np. 60")

        val resultCard = card()
        val negoCard = card()
        val suggestCard = card()

        fun currentInput() = CalcInput(
            buyPrice = Fmt.parse(buyF.text.toString()),
            sellPrice = Fmt.parse(sellF.text.toString()),
            washing = Fmt.parse(washF.text.toString()),
            repair = Fmt.parse(repairF.text.toString()),
            packaging = Fmt.parse(packF.text.toString()),
            travel = Fmt.parse(travelF.text.toString()),
            promotion = Fmt.parse(promoF.text.toString()),
            buyerFeePct = Fmt.parse(feePctF.text.toString()),
            buyerFeeFixed = Fmt.parse(feeFixedF.text.toString()),
            shipping = Fmt.parse(shipF.text.toString())
        )

        fun line(parent: LinearLayout, label: String, value: String, color: Int = textMain, bold: Boolean = false) {
            val r = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            r.addView(tv(label, 14f, textMuted), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(tv(value, 15f, color, bold))
            r.setPadding(0, dp(3), 0, dp(3))
            parent.addView(r)
        }

        fun refresh() {
            prefs.edit()
                .putString("calc_feepct", feePctF.text.toString())
                .putString("calc_feefixed", feeFixedF.text.toString())
                .apply()
            val inp = currentInput()
            val r = Calc.compute(inp)
            val target = Fmt.parse(targetF.text.toString())

            resultCard.removeAllViews()
            resultCard.addView(tv("Zysk na czysto", 13f, textMuted, bold = true))
            resultCard.addView(tv(Fmt.zl(r.profit), 32f, profitColor(r.profit), bold = true)
                .apply { setPadding(0, dp(2), 0, dp(2)) })
            resultCard.addView(tv(r.verdict, 15f, gold, bold = true)
                .apply { setPadding(0, 0, 0, dp(8)) })
            line(resultCard, "Dostajesz z Vinted (100% ceny)", Fmt.zl(max(0.0, inp.sellPrice)))
            line(resultCard, "Cena zakupu", "-" + Fmt.zl(max(0.0, inp.buyPrice)))
            line(resultCard, "Koszty własne", "-" + Fmt.zl(r.ownCosts))
            if (inp.promotion > 0) line(resultCard, "Podbicie / Ekspozycja", "-" + Fmt.zl(inp.promotion))
            line(resultCard, "Marża (zysk / cena)", r.marginPct?.let { Fmt.pct(it) } ?: "—")
            line(resultCard, "ROI (zysk / zakup)",
                r.roiPct?.let { Fmt.pct(it) } ?: "— (zakup 0 zł)")
            if (target > 0 && isUnlocked()) {
                line(resultCard, "Cena min. dla zysku ${Fmt.zl(target)}",
                    Fmt.zl(Calc.minPriceForProfit(inp, target)), gold, bold = true)
                line(resultCard, "Maks. cena zakupu dla tego zysku",
                    Fmt.zl(Calc.maxBuyPrice(inp, target)))
            }
            resultCard.addView(tv("Ile zapłaci kupujący (tego nie płacisz Ty):", 13f, textMuted, bold = true)
                .apply { setPadding(0, dp(10), 0, dp(2)) })
            line(resultCard, "Cena rzeczy", Fmt.zl(max(0.0, inp.sellPrice)))
            line(resultCard, "Opłata Vinted (zwykle 5% + 2,90 zł)", Fmt.zl(r.buyerFee))
            line(resultCard, "Wysyłka", Fmt.zl(max(0.0, inp.shipping)))
            line(resultCard, "Razem kupujący", Fmt.zl(r.buyerTotal), gold, bold = true)
            resultCard.addView(tv(
                "Wysoka suma po stronie kupującego może zniechęcać — czasem niższa cena " +
                    "rzeczy sprzedaje się szybciej.",
                12f, textMuted
            ).apply { setPadding(0, dp(8), 0, 0) })

            negoCard.removeAllViews()
            negoCard.addView(tv("Symulator negocjacji", 17f, textMain, bold = true)
                .apply { setPadding(0, 0, 0, dp(6)) })
            negoCard.addView(tv(
                "Kupujący na Vinted często negocjują. Twój zysk przy ofercie niższej od ceny wystawienia:",
                13f, textMuted
            ).apply { setPadding(0, 0, 0, dp(6)) })
            for (pct in listOf(10.0, 20.0, 30.0)) {
                val (offer, profit) = Calc.profitAtOffer(inp, pct)
                line(negoCard, "Oferta -${pct.toInt()}% (${Fmt.zl(offer)})",
                    "zysk " + Fmt.zl(profit), profitColor(profit), bold = true)
            }
            val want = Fmt.parse(wantF.text.toString())
            if (want > 0) {
                negoCard.addView(tv("Cena wystawienia z zapasem (chcesz dostać ${Fmt.zl(want)}):",
                    13f, textMuted, bold = true).apply { setPadding(0, dp(10), 0, dp(2)) })
                for (buf in listOf(10.0, 15.0, 20.0)) {
                    line(negoCard, "Wystaw za (+${buf.toInt()}%)",
                        Fmt.zl(Calc.listingWithBuffer(want, buf)), gold, bold = true)
                }
            }

            suggestCard.removeAllViews()
            suggestCard.addView(tv("Sugerowana cena", 17f, textMain, bold = true)
                .apply { setPadding(0, 0, 0, dp(6)) })
            val shop = Fmt.parse(shopF.text.toString())
            if (shop > 0) {
                val (lo, hi) = Calc.suggestedRange(shop, condSp.selectedItem.toString())
                suggestCard.addView(tv(
                    "Dla stanu „${condSp.selectedItem}” i ceny sklepowej ${Fmt.zl(shop)} " +
                        "Vinted podpowiada zwykle ${Fmt.zl(lo)} – ${Fmt.zl(hi)}.",
                    14f, textMain
                ))
            } else {
                suggestCard.addView(tv(
                    "Wpisz cenę sklepową rzeczy, a pokażemy widełki wg stanu " +
                        "(nowa 60–80%, bardzo dobry 40–60%, dobry/zadowalający 20–40% ceny sklepowej).",
                    13f, textMuted
                ))
            }
        }

        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        listOf(buyF, sellF, washF, repairF, packF, travelF, promoF, shipF,
            feePctF, feeFixedF, targetF, shopF, wantF).forEach { it.addTextChangedListener(watcher) }
        condSp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) = refresh()
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        labeled(this, "Cena zakupu (zł)", buyF)
        labeled(this, "Cena sprzedaży / wystawienia (zł)", sellF)
        addView(row(
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Pranie (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(washF)
            },
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Naprawa (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(repairF)
            }
        ))
        addView(row(
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Pakowanie (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(packF)
            },
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Dojazd do paczkomatu (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(travelF)
            }
        ))
        labeled(this, "Podbicie / Ekspozycja szafy (zł, opcjonalnie)", promoF)
        addView(resultCard)

        sectionTitle(this, "Koszt po stronie kupującego")
        labeled(this, "Wysyłka płacona przez kupującego (zł)", shipF)
        addView(row(
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Opłata Vinted %", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(feePctF)
            },
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Opłata stała (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(feeFixedF)
            }
        ))
        addView(tv(
            "Wartości „zwykle” (5% + 2,90 zł) możesz edytować — cennik Vinted może się zmienić. " +
                "Wynik powyżej odświeża się na żywo.",
            12f, textMuted
        ).apply { setPadding(0, 0, 0, dp(6)) })

        sectionTitle(this, "Rozbudowane dane")
        if (isUnlocked()) {
            unlockStatusCard()?.let { addView(it) }
            labeled(this, "Docelowy zysk (zł)", targetF)
            labeled(this, "Chcę dostać co najmniej (zł)", wantF)
            addView(negoCard)
            labeled(this, "Cena sklepowa nowej rzeczy (zł)", shopF)
            labeled(this, "Stan rzeczy", condSp)
            addView(suggestCard)
        } else {
            addView(unlockCard(
                "Negocjacje, obniżki i sugerowana cena",
                "Symulator negocjacji (-10/-20/-30%), cena wystawienia z zapasem, " +
                    "cena minimalna dla docelowego zysku i sugerowana cena z ceny sklepowej.\n\n" +
                    "Przykład: oferta -20% przy cenie 69 zł to 55,20 zł — zobaczysz od razu, " +
                    "ile wtedy zarobisz."
            ))
        }

        addView(btn("Zapisz jako rzecz w magazynie", primary = false) {
            val inp = currentInput()
            editingItem = Item(
                buyPrice = inp.buyPrice, costs = inp.washing + inp.repair + inp.packaging + inp.travel,
                promotion = inp.promotion, listPrice = inp.sellPrice,
                condition = condSp.selectedItem.toString()
            )
            subScreen = "formularz"
            render()
        })
        refresh()
    }

    // ------------------------------------------------------------ Rzeczy

    private fun itemCard(item: Item): LinearLayout {
        val c = card()
        val titleRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val titleText = listOf(item.brand, item.name).filter { it.isNotBlank() }
            .joinToString(" ").ifBlank { "Bez nazwy" }
        titleRow.addView(tv(titleText, 16f, textMain, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(tv(Fmt.zl(item.profit), 16f, profitColor(item.profit), bold = true))
        c.addView(titleRow)
        val meta = mutableListOf<String>()
        meta += item.status
        if (item.size.isNotBlank()) meta += "rozmiar ${item.size}"
        meta += item.condition
        if (item.sample) meta += "PRZYKŁAD"
        c.addView(tv(meta.joinToString(" • "), 13f, textMuted).apply {
            setPadding(0, dp(3), 0, dp(3))
        })
        val priceLine = if (item.isSold && item.sellPrice > 0)
            "Sprzedano za ${Fmt.zl(item.sellPrice)} • koszty ${Fmt.zl(item.totalCosts)}"
        else
            "Cena wystawienia ${Fmt.zl(item.listPrice)} • koszty ${Fmt.zl(item.totalCosts)}"
        c.addView(tv(priceLine, 13f, textMuted))
        when {
            item.status == Status.SOLD_SHIP -> {
                val left = ShipDeadline.daysLeft(item.soldAt)
                val dl = Fmt.dateStr(ShipDeadline.deadline(item.soldAt))
                val msg = when {
                    left < 0 -> "⚠ Po terminie nadania! Termin był $dl"
                    left == 0 -> "⏰ Nadaj dziś! Termin nadania: $dl"
                    left == 1 -> "⏰ Został 1 dzień na nadanie (do $dl)"
                    else -> "⏰ Zostało $left dni na nadanie (do $dl)"
                }
                c.addView(tv(msg, 14f, if (left <= 1) red else gold, bold = true)
                    .apply { setPadding(0, dp(6), 0, 0) })
            }
            item.isStale30() -> c.addView(tv(
                "⚠ Wystawione ${item.daysListed()} dni — rozważ obniżkę lub Podbicie",
                14f, red, bold = true).apply { setPadding(0, dp(6), 0, 0) })
            item.isStale14() -> c.addView(tv(
                "Wystawione ${item.daysListed()} dni — rozważ obniżkę lub Podbicie",
                14f, gold, bold = true).apply { setPadding(0, dp(6), 0, 0) })
            item.status == Status.LISTED && item.listedAt > 0 -> c.addView(tv(
                "Wystawione ${item.daysListed()} dni temu", 13f, textMuted)
                .apply { setPadding(0, dp(6), 0, 0) })
        }
        c.isClickable = true
        c.setOnClickListener { itemActions(item) }
        return c
    }

    private fun itemActions(item: Item) {
        val options = mutableListOf("Edytuj", "Zmień status")
        if (item.status == Status.LISTED) options += "Kalkulator obniżki (-10/-20/-30%)"
        options += "Usuń"
        AlertDialog.Builder(this)
            .setTitle(listOf(item.brand, item.name).filter { it.isNotBlank() }
                .joinToString(" ").ifBlank { "Rzecz" })
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Edytuj" -> { editingItem = item; subScreen = "formularz"; render() }
                    "Zmień status" -> changeStatus(item)
                    "Kalkulator obniżki (-10/-20/-30%)" -> discountDialog(item)
                    "Usuń" -> AlertDialog.Builder(this)
                        .setTitle("Usunąć rzecz?")
                        .setMessage("„${item.name}” zniknie z magazynu. Tej operacji nie cofniesz.")
                        .setPositiveButton("Usuń") { _, _ ->
                            items.remove(item); saveItems(); render(); toast("Usunięto")
                        }
                        .setNegativeButton("Anuluj", null)
                        .show()
                }
            }
            .show()
    }

    private fun changeStatus(item: Item) {
        AlertDialog.Builder(this)
            .setTitle("Status rzeczy")
            .setItems(Status.ALL.toTypedArray()) { _, which ->
                val now = System.currentTimeMillis()
                item.status = Status.ALL[which]
                when (item.status) {
                    Status.LISTED -> if (item.listedAt == 0L) item.listedAt = now
                    Status.SOLD_SHIP -> {
                        if (item.soldAt == 0L) item.soldAt = now
                        if (item.sellPrice <= 0) item.sellPrice = item.listPrice
                    }
                    Status.SENT -> if (item.sentAt == 0L) item.sentAt = now
                }
                saveItems(); render()
                toast("Status: ${item.status}")
            }
            .show()
    }

    private fun discountDialog(item: Item) {
        if (!isUnlocked()) {
            AlertDialog.Builder(this)
                .setTitle("🔒 Kalkulator obniżki")
                .setMessage(
                    "Rozbudowane dane: zysk po obniżce o 10/20/30% i symulator negocjacji.\n\n" +
                        "Jedna reklama z nagrodą odblokowuje wszystkie rozbudowane dane na 24 godziny."
                )
                .setPositiveButton("Obejrzyj reklamę i odblokuj na 24 godziny") { _, _ -> requestUnlock() }
                .setNegativeButton("Nie teraz", null)
                .show()
            return
        }
        val sb = StringBuilder()
        sb.append("Obecna cena: ${Fmt.zl(item.listPrice)}, zysk ${Fmt.zl(item.profit)}\n\n")
        for (pct in listOf(10.0, 20.0, 30.0)) {
            val (newPrice, newProfit) = Calc.afterDiscount(item.listPrice, item.totalCosts, pct)
            sb.append("-${pct.toInt()}% → ${Fmt.zl(newPrice)} (zysk ${Fmt.zl(newProfit)})\n")
        }
        sb.append("\nObniżka w aplikacji zmienia tylko Twoje notatki — " +
            "cenę na Vinted zmień ręcznie w ogłoszeniu.")
        val labels = arrayOf("Zastosuj -10%", "Zastosuj -20%", "Zastosuj -30%", "Zamknij")
        AlertDialog.Builder(this)
            .setTitle("Kalkulator obniżki")
            .setMessage(sb.toString())
            .setItems(labels) { _, which ->
                if (which < 3) {
                    val pct = listOf(10.0, 20.0, 30.0)[which]
                    item.listPrice = Calc.afterDiscount(item.listPrice, item.totalCosts, pct).first
                    saveItems(); render()
                    toast("Nowa cena w magazynie: ${Fmt.zl(item.listPrice)}")
                }
            }
            .show()
    }

    private fun itemsScreen(): View = screenScroll {
        header(this, "Rzeczy", "Twój magazyn sprzedaży na Vinted (${items.size})")
        val searchF = input("Szukaj po nazwie lub marce…", searchQuery)
        searchF.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString() ?: ""
                if (q != searchQuery) {
                    searchQuery = q
                    render()
                    // przywroc fokus i kursor w polu wyszukiwania
                    val root = content.getChildAt(0) as? ScrollView
                    val col = root?.getChildAt(0) as? LinearLayout
                    (col?.getChildAt(2) as? EditText)?.let {
                        it.requestFocus(); it.setSelection(it.text.length)
                    }
                }
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        addView(searchF)

        val chips = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        val chipScroll = android.widget.HorizontalScrollView(this@MainActivity).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        }
        fun chip(label: String, value: String?) {
            val active = statusFilter == value
            val b = smallBtn(label) { statusFilter = value; render() }
            b.background = rounded(if (active) greenDark else surface2, 20, if (active) null else line)
            b.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
            chips.addView(b)
        }
        chip("Wszystkie", null)
        for (s in Status.ALL) chip(s, s)
        chipScroll.addView(chips)
        addView(chipScroll)

        addView(btn("＋ Dodaj rzecz") {
            editingItem = null; subScreen = "formularz"; render()
        })

        val filtered = items.filter { item ->
            (statusFilter == null || item.status == statusFilter) &&
                (searchQuery.isBlank() ||
                    item.name.contains(searchQuery, ignoreCase = true) ||
                    item.brand.contains(searchQuery, ignoreCase = true))
        }.sortedWith(compareBy<Item> { Status.ALL.indexOf(it.status) }
            .thenByDescending { it.addedAt })

        if (filtered.isEmpty()) {
            val c = card()
            c.addView(tv(
                if (items.isEmpty()) "Magazyn jest pusty. Dodaj pierwszą rzecz przyciskiem powyżej."
                else "Brak rzeczy dla tego filtra / wyszukiwania.",
                15f, textMuted
            ))
            addView(c)
        } else {
            for (item in filtered) addView(itemCard(item))
        }
    }

    private fun itemFormScreen(): View = screenScroll {
        val existing = editingItem?.takeIf { draft -> items.any { it.id == draft.id } }
        val draft = editingItem ?: Item()
        header(this, if (existing != null) "Edytuj rzecz" else "Nowa rzecz")

        val nameF = input("np. Kurtka jeansowa", draft.name)
        val brandF = input("np. Reserved", draft.brand)
        val catSp = spinner(Categories.ALL, draft.category)
        val sizeF = input("np. M / 42", draft.size)
        val condSp = spinner(Conditions.ALL, draft.condition)
        val colorF = input("np. niebieski", draft.color)
        val buyF = input("0 = z własnej szafy", if (draft.buyPrice > 0) numStr(draft.buyPrice) else "", numeric = true)
        val costsF = input("pranie, pakowanie, dojazd…", if (draft.costs > 0) numStr(draft.costs) else "", numeric = true)
        val promoF = input("opcjonalnie", if (draft.promotion > 0) numStr(draft.promotion) else "", numeric = true)
        val listF = input("np. 69", if (draft.listPrice > 0) numStr(draft.listPrice) else "", numeric = true)
        val sellF = input("po sprzedaży (opcjonalnie)", if (draft.sellPrice > 0) numStr(draft.sellPrice) else "", numeric = true)
        val statusSp = spinner(Status.ALL, draft.status)
        val parcelSp = spinner(ParcelSizes.ALL, draft.parcelSize)
        val notesF = input("Notatki…", draft.notes, multiline = true)

        labeled(this, "Nazwa *", nameF)
        labeled(this, "Marka", brandF)
        labeled(this, "Kategoria", catSp)
        addView(row(
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Rozmiar", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(sizeF)
            },
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Kolor", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(colorF)
            }
        ))
        labeled(this, "Stan", condSp)
        addView(row(
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Cena zakupu (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(buyF)
            },
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Koszty własne (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(costsF)
            }
        ))
        labeled(this, "Podbicie / Ekspozycja (zł)", promoF)
        addView(row(
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Cena wystawienia (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(listF)
            },
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Cena sprzedaży (zł)", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(sellF)
            }
        ))
        labeled(this, "Status", statusSp)
        labeled(this, "Rozmiar paczki", parcelSp)
        labeled(this, "Notatki", notesF)

        addView(btn("Zapisz rzecz") {
            if (nameF.text.toString().isBlank()) {
                toast("Podaj nazwę rzeczy"); return@btn
            }
            val now = System.currentTimeMillis()
            val item = existing ?: Item()
            item.name = nameF.text.toString().trim()
            item.brand = brandF.text.toString().trim()
            item.category = catSp.selectedItem.toString()
            item.size = sizeF.text.toString().trim()
            item.condition = condSp.selectedItem.toString()
            item.color = colorF.text.toString().trim()
            item.buyPrice = Fmt.parse(buyF.text.toString())
            item.costs = Fmt.parse(costsF.text.toString())
            item.promotion = Fmt.parse(promoF.text.toString())
            item.listPrice = Fmt.parse(listF.text.toString())
            item.sellPrice = Fmt.parse(sellF.text.toString())
            item.parcelSize = parcelSp.selectedItem.toString()
            item.notes = notesF.text.toString().trim()
            val newStatus = statusSp.selectedItem.toString()
            item.status = newStatus
            when (newStatus) {
                Status.LISTED -> if (item.listedAt == 0L) item.listedAt = now
                Status.SOLD_SHIP -> {
                    if (item.soldAt == 0L) item.soldAt = now
                    if (item.sellPrice <= 0) item.sellPrice = item.listPrice
                }
                Status.SENT -> if (item.sentAt == 0L) item.sentAt = now
            }
            if (existing == null) items.add(item)
            saveItems()
            editingItem = null
            subScreen = null
            tab = 2
            render()
            toast("Zapisano")
        })
        addView(btn("Anuluj", primary = false) {
            editingItem = null; subScreen = null; render()
        })
    }

    private fun numStr(v: Double): String =
        if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format(java.util.Locale.US, "%.2f", v).replace('.', ',')

    // ------------------------------------------------------------ Generator ogłoszenia

    private fun checklistCard(title: String, entries: List<String>, prefKey: String): LinearLayout {
        val c = card()
        val done = (prefs.getString(prefKey, "") ?: "").split(",")
            .mapNotNull { it.toIntOrNull() }.toMutableSet()
        val progress = tv("", 13f, gold, bold = true)
        fun updateProgress() {
            progress.text = "Postęp: ${done.size}/${entries.size}"
        }
        c.addView(tv(title, 17f, textMain, bold = true))
        c.addView(progress.apply { setPadding(0, dp(4), 0, dp(6)) })
        entries.forEachIndexed { idx, label ->
            val cb = CheckBox(this).apply {
                text = label
                textSize = 14f
                setTextColor(textMain)
                isChecked = idx in done
                buttonTintList = android.content.res.ColorStateList.valueOf(green)
                setPadding(0, dp(4), 0, dp(4))
                setOnCheckedChangeListener { _, checked ->
                    if (checked) done += idx else done -= idx
                    prefs.edit().putString(prefKey, done.joinToString(",")).apply()
                    updateProgress()
                }
            }
            c.addView(cb)
        }
        updateProgress()
        return c
    }

    private fun generatorScreen(): View = screenScroll {
        header(this, "Generator ogłoszenia",
            "Wypełnij pola — dostaniesz tytuł i opis gotowe do wklejenia na Vinted. " +
                "To szablony, nie AI. Wady opisuj uczciwie.")

        val brandF = input("np. Zara")
        val nameF = input("np. Sukienka midi w kwiaty")
        val catSp = spinner(Categories.ALL, "Ubrania damskie")
        val sizeF = input("np. M")
        val condSp = spinner(Conditions.ALL, "Bardzo dobry")
        val colorF = input("np. zielony")
        val materialF = input("np. 100% wiskoza")
        val dimsF = input("np. długość 110 cm, biust 2×48 cm")
        val flawsF = input("np. mała plamka przy dole (zdjęcie nr 4)", multiline = true)
        val reasonF = input("np. za mała, kupiona na wyprzedaży")
        val parcelSp = spinner(ParcelSizes.ALL, "Mała")

        val resultCard = card()
        resultCard.visibility = View.GONE

        labeled(this, "Marka", brandF)
        labeled(this, "Nazwa / model *", nameF)
        labeled(this, "Kategoria", catSp)
        addView(row(
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Rozmiar", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(sizeF)
            },
            LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv("Kolor", 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                addView(colorF)
            }
        ))
        labeled(this, "Stan", condSp)
        labeled(this, "Materiał / skład", materialF)
        labeled(this, "Wymiary", dimsF)
        labeled(this, "Wady (uczciwie — to chroni przed zwrotem)", flawsF)
        labeled(this, "Powód sprzedaży", reasonF)
        labeled(this, "Rozmiar paczki", parcelSp)

        addView(btn("Generuj ogłoszenie") {
            if (nameF.text.toString().isBlank() && brandF.text.toString().isBlank()) {
                toast("Podaj nazwę lub markę"); return@btn
            }
            val inp = ListingInput(
                brand = brandF.text.toString(), name = nameF.text.toString(),
                category = catSp.selectedItem.toString(), size = sizeF.text.toString(),
                condition = condSp.selectedItem.toString(), color = colorF.text.toString(),
                material = materialF.text.toString(), dimensions = dimsF.text.toString(),
                flaws = flawsF.text.toString(), reason = reasonF.text.toString(),
                parcelSize = parcelSp.selectedItem.toString()
            )
            resultCard.removeAllViews()
            resultCard.visibility = View.VISIBLE
            resultCard.addView(tv("Tytuł ogłoszenia", 17f, textMain, bold = true)
                .apply { setPadding(0, 0, 0, dp(8)) })
            val allTitles = ListingGen.titles(inp)
            val shownTitles = if (isUnlocked()) allTitles else allTitles.take(1)
            for (t in shownTitles) {
                val r = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(4), 0, dp(4))
                }
                r.addView(tv("• $t  (${t.length} zn.)", 14f, textMain),
                    LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(smallBtn("Kopiuj") { copyText("Tytuł", t) })
                resultCard.addView(r)
            }
            val descVariants = if (isUnlocked())
                listOf("Opis standard" to true, "Opis krótki" to false)
            else listOf("Opis standard" to true)
            for ((label, premium) in descVariants) {
                val desc = ListingGen.description(inp, premium)
                resultCard.addView(tv("$label (${desc.length} znaków)", 15f, gold, bold = true)
                    .apply { setPadding(0, dp(14), 0, dp(6)) })
                resultCard.addView(tv(desc, 14f, textMain).apply {
                    background = rounded(surface2, 12, line)
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                })
                val btnRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(8), 0, 0)
                }
                btnRow.addView(smallBtn("Kopiuj opis") { copyText("Opis", desc) },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) })
                btnRow.addView(smallBtn("Udostępnij") { shareText(desc) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                resultCard.addView(btnRow)
            }
            if (!isUnlocked()) {
                resultCard.addView(tv(
                    "🔒 Generator premium (dodatkowe tytuły i opis krótki) jest częścią " +
                        "rozbudowanych danych.",
                    13f, textMuted
                ).apply { setPadding(0, dp(14), 0, dp(8)) })
                resultCard.addView(btn("Obejrzyj reklamę i odblokuj rozbudowane dane na 24 godziny") { requestUnlock() })
            }
            toast("Gotowe — skopiuj i wklej na Vinted")
        })
        addView(resultCard)

        sectionTitle(this, "Checklista zdjęć")
        addView(checklistCard("Zdjęcia do ogłoszenia", ListingGen.photoChecklist, "check_photos"))
        sectionTitle(this, "Checklista wysyłki")
        addView(checklistCard("Przed nadaniem paczki", ListingGen.shipChecklist, "check_ship"))
    }

    // ------------------------------------------------------------ Więcej

    private fun moreScreen(): View = screenScroll {
        header(this, "Więcej")
        unlockStatusCard()?.let { addView(it) }
        addView(btn("📊 Statystyki szczegółowe (rozbudowane dane)") {
            subScreen = "statystyki"; render()
        })
        addView(btn("💬 Szablony odpowiedzi do kupujących", primary = false) {
            subScreen = "szablony"; render()
        })
        sectionTitle(this, "Twoje dane")
        if (isUnlocked()) {
            addView(btn("Eksportuj rzeczy do CSV", primary = false) { exportCsv() })
            addView(btn("Kopia zapasowa (eksport JSON)", primary = false) { exportBackup() })
            addView(btn("Przywróć kopię zapasową (import JSON)", primary = false) { importBackup() })
        } else {
            addView(unlockCard(
                "Eksport CSV i kopia zapasowa",
                "Rozbudowane dane: eksport magazynu do CSV oraz kopia zapasowa JSON " +
                    "(eksport i import). Twoje rzeczy w aplikacji działają zawsze za darmo."
            ))
        }
        addView(btn("Usuń wszystkie moje dane z aplikacji", primary = false) {
            AlertDialog.Builder(this@MainActivity)
                .setTitle("Usunąć wszystkie dane?")
                .setMessage(
                    "Znikną wszystkie rzeczy, ustawienia i odblokowanie rozbudowanych " +
                        "danych zapisane na tym telefonie. Tej operacji nie cofniesz. " +
                        "Wcześniej możesz zrobić kopię zapasową JSON."
                )
                .setPositiveButton("Usuń wszystko") { _, _ ->
                    items.clear()
                    prefs.edit().clear().apply()
                    saveItems()
                    render()
                    toast("Usunięto wszystkie dane")
                }
                .setNegativeButton("Anuluj", null)
                .show()
        })
        if (items.any { it.sample }) {
            addView(btn("Usuń przykładowe dane", primary = false) {
                items.removeAll { it.sample }; saveItems(); render()
                toast("Usunięto przykładowe dane")
            })
        }
        sectionTitle(this, "Informacje")
        addView(btn("Prywatność i informacje", primary = false) {
            subScreen = "prywatnosc"; render()
        })
        if (GoogleRewardedProvider.isPrivacyOptionsRequired(this@MainActivity)) {
            addView(btn("Ustawienia prywatności reklam (zgoda RODO)", primary = false) {
                GoogleRewardedProvider.showPrivacyOptions(this@MainActivity)
            })
        }
        val c = card()
        c.addView(tv("ZyskFlip 1.0", 16f, textMain, bold = true))
        c.addView(tv(
            "Klasyczne dane zawsze za darmo i bez limitu. Rozbudowane dane odblokowujesz " +
                "jedną reklamą z nagrodą na 24 godziny — bez banerów i wyskakujących reklam.",
            14f, textMuted
        ).apply { setPadding(0, dp(6), 0, 0) })
        addView(c)
    }

    private fun privacyScreen(): View = screenScroll {
        header(this, "Prywatność i informacje")
        val c = card()
        val paragraphs = listOf(
            "Aplikacja nieoficjalna" to
                "ZyskFlip nie jest powiązany z Vinted ani przez Vinted wspierany. " +
                "Nazwa Vinted należy do jej właściciela. Aplikacja nie loguje się na Twoje konto, " +
                "nie pobiera ogłoszeń i niczego nie wystawia automatycznie — wszystkie dane " +
                "wpisujesz ręcznie, a generator daje tekst do wklejenia. Dzięki temu Twoje konto " +
                "nie jest narażone na blokadę za automatyzację.",
            "Twoje dane" to
                "Twoje rzeczy i ustawienia zostają lokalnie na telefonie — aplikacja nie ma " +
                "konta i nie wysyła ich na żaden serwer. Rozbudowane dane odblokowujesz " +
                "reklamą z nagrodą Google AdMob, pokazywaną tylko po Twoim tapnięciu. " +
                "Google może przetwarzać identyfikator reklamowy urządzenia i dane " +
                "o wyświetleniu reklamy; przed pierwszą reklamą zobaczysz formularz zgody " +
                "RODO (UMP), a zgodę zmienisz w Więcej → Ustawienia prywatności reklam. " +
                "Pełna polityka prywatności jest w repozytorium aplikacji na GitHubie.",
            "Jak działa Vinted (wartości „zwykle”)" to
                "Sprzedający płaci 0 zł prowizji i dostaje 100% swojej ceny do Portfela Vinted. " +
                "Kupujący płaci obowiązkową opłatę Vinted (zwykle 5% ceny + 2,90 zł) oraz wysyłkę. " +
                "Płatne dla sprzedającego są tylko opcjonalne promocje: Podbicie i Ekspozycja szafy. " +
                "Po sprzedaży masz 5 dni roboczych na nadanie paczki. Cennik Vinted może się " +
                "zmienić — wartości w kalkulatorze są edytowalne.",
            "Zastrzeżenia" to
                "Obliczenia są szacunkowe i zależą od danych, które wpiszesz. To nie jest porada " +
                "podatkowa ani finansowa. Sprzedaż na większą skalę może wiązać się z obowiązkami " +
                "podatkowymi — w razie wątpliwości skonsultuj się z księgowym."
        )
        for ((title, body) in paragraphs) {
            c.addView(tv(title, 16f, gold, bold = true).apply { setPadding(0, dp(10), 0, dp(4)) })
            c.addView(tv(body, 14f, textMain))
        }
        addView(c)
        addView(btn("Wróć", primary = false) { subScreen = null; render() })
    }

    // ------------------------------------------------------------ Statystyki

    private class BarChartView(context: Context) : View(context) {
        var data: List<Pair<String, Double>> = emptyList()
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#22C55E") }
        private val negPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#F87171") }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#A9BCD6"); textSize = 30f; textAlign = Paint.Align.CENTER
        }
        private val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 30f; textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (data.isEmpty()) return
            val maxAbs = max(1.0, data.maxOf { kotlin.math.abs(it.second) })
            val slotW = width.toFloat() / data.size
            val chartH = height - 90f
            val zeroY = chartH * 0.82f
            data.forEachIndexed { idx, (label, value) ->
                val cx = slotW * idx + slotW / 2
                val barW = slotW * 0.55f
                val h = (kotlin.math.abs(value) / maxAbs * (chartH * 0.72f)).toFloat()
                val top = if (value >= 0) zeroY - h else zeroY
                val bottom = if (value >= 0) zeroY else zeroY + h
                canvas.drawRoundRect(cx - barW / 2, top, cx + barW / 2, bottom, 10f, 10f,
                    if (value >= 0) barPaint else negPaint)
                canvas.drawText(Fmt.zl(value).removeSuffix(" zł"), cx,
                    if (value >= 0) top - 10f else bottom + 36f, valPaint)
                canvas.drawText(label, cx, height - 14f, textPaint)
            }
        }
    }

    private fun statsScreen(): View = screenScroll {
        header(this, "Statystyki szczegółowe")
        if (!isUnlocked()) {
            addView(unlockCard(
                "Statystyki szczegółowe",
                "Wykres zysku wg miesięcy, zysk wg kategorii, średni czas sprzedaży, " +
                    "średni zysk na rzecz, najlepszy i najsłabszy flip oraz licznik roczny " +
                    "sprzedaży (DAC7).\n\n" +
                    "Przykład (dane przykładowe): grudzień +412,50 zł, najlepszy flip +86,00 zł.\n\n" +
                    "Podstawowe liczby (zysk w tym miesiącu, wystawione, do wysyłki) " +
                    "zawsze widzisz za darmo na Pulpicie."
            ))
            addView(btn("Wróć", primary = false) { subScreen = null; render() })
            return@screenScroll
        }
        unlockStatusCard()?.let { addView(it) }
        val stats = StatsCalc.compute(items)
        addView(row(
            statBox("ZYSK ZREALIZOWANY", Fmt.zl(stats.realizedProfit), profitColor(stats.realizedProfit)),
            statBox("PRZEWIDYWANY ZYSK", Fmt.zl(stats.expectedProfit), profitColor(stats.expectedProfit))
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(12) })
        addView(row(
            statBox("SPRZEDANE RZECZY", stats.soldCount.toString()),
            statBox("ŚR. CZAS SPRZEDAŻY",
                stats.avgDaysToSell?.let { "${Fmt.pct(it).removeSuffix("%")} dni" } ?: "—")
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(12) })
        addView(row(
            statBox("ŚR. ZYSK NA RZECZ",
                if (stats.soldCount > 0) Fmt.zl(stats.realizedProfit / stats.soldCount) else "—"),
            statBox("ZALEGAJĄCE >30 DNI", stats.staleCount.toString(),
                if (stats.staleCount > 0) red else textMain)
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(12) })

        if (stats.profitByMonth.isNotEmpty()) {
            sectionTitle(this, "Zysk wg miesiąca sprzedaży (zł)")
            val c = card()
            val chart = BarChartView(this@MainActivity).apply {
                data = stats.profitByMonth.map { Fmt.monthLabel(it.first) to it.second }
                layoutParams = LinearLayout.LayoutParams(-1, dp(190))
            }
            c.addView(chart)
            addView(c)
        }
        if (stats.profitByCategory.isNotEmpty()) {
            sectionTitle(this, "Zysk wg kategorii")
            val c = card()
            for ((cat, profit) in stats.profitByCategory) {
                val r = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
                r.addView(tv(cat, 14f, textMuted), LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(tv(Fmt.zl(profit), 15f, profitColor(profit), bold = true))
                r.setPadding(0, dp(3), 0, dp(3))
                c.addView(r)
            }
            addView(c)
        }
        if (stats.best != null) {
            val c = card()
            c.addView(tv("🏆 Najlepszy flip", 15f, gold, bold = true))
            c.addView(tv("${stats.best.brand} ${stats.best.name} — ${Fmt.zl(stats.best.profit)}",
                15f, textMain).apply { setPadding(0, dp(4), 0, 0) })
            if (stats.worst != null && stats.worst.id != stats.best.id) {
                c.addView(tv("Najsłabszy flip", 15f, textMuted, bold = true)
                    .apply { setPadding(0, dp(12), 0, 0) })
                c.addView(tv("${stats.worst.brand} ${stats.worst.name} — ${Fmt.zl(stats.worst.profit)}",
                    15f, textMain).apply { setPadding(0, dp(4), 0, 0) })
            }
            addView(c)
        }
        val dac = card()
        dac.addView(tv("Sprzedaż w tym roku", 16f, textMain, bold = true))
        dac.addView(tv(
            "${stats.yearSalesCount} transakcji • suma ${Fmt.zl(stats.yearSalesSum)}",
            20f, gold, bold = true
        ).apply { setPadding(0, dp(6), 0, dp(6)) })
        dac.addView(tv(
            "Informacyjnie: w ramach przepisów DAC7 platformy takie jak Vinted raportują " +
                "sprzedających, którzy w roku kalendarzowym dokonają co najmniej 30 sprzedaży " +
                "lub przekroczą 2000 EUR przychodu. Sam raport nie oznacza automatycznie podatku — " +
                "to nie jest porada podatkowa. Licznik liczy tylko rzeczy zapisane w tej aplikacji.",
            13f, textMuted
        ))
        addView(dac)
        addView(btn("Wróć", primary = false) { subScreen = null; render() })
    }

    // ------------------------------------------------------------ Szablony odpowiedzi

    private fun templatesScreen(): View = screenScroll {
        header(this, "Szablony odpowiedzi",
            "Uzupełnij pola, popraw tekst po swojemu i kopiuj do rozmowy na Vinted. " +
                "Płatności zawsze przez Vinted — nigdy poza platformą.")

        fun templateCard(
            title: String,
            fields: List<Pair<String, EditText>>,
            generate: () -> String
        ) {
            val c = card()
            c.addView(tv(title, 16f, textMain, bold = true).apply { setPadding(0, 0, 0, dp(8)) })
            for ((label, field) in fields) {
                c.addView(tv(label, 13f, textMuted, bold = true).apply { setPadding(0, dp(4), 0, dp(4)) })
                c.addView(field)
            }
            val preview = input("", "", multiline = true)
            preview.minLines = 4
            fun refreshPreview() { preview.setText(generate()) }
            val watcher = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { refreshPreview() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, cc: Int) {}
            }
            fields.forEach { it.second.addTextChangedListener(watcher) }
            refreshPreview()
            c.addView(tv("Tekst (możesz edytować przed kopiowaniem)", 13f, textMuted, bold = true)
                .apply { setPadding(0, dp(4), 0, dp(4)) })
            c.addView(preview)
            val btnRow = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            btnRow.addView(smallBtn("Kopiuj") { copyText(title, preview.text.toString()) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(8) })
            btnRow.addView(smallBtn("Udostępnij") { shareText(preview.text.toString()) },
                LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(btnRow)
            addView(c)
        }

        val lowMy = input("np. 30 zł")
        val lowCounter = input("np. 55 zł")
        templateCard("Odpowiedź na niską ofertę",
            listOf("Oferta kupującego" to lowMy, "Twoja kontroferta" to lowCounter)
        ) { ReplyTemplates.lowOffer(lowMy.text.toString(), lowCounter.text.toString()) }

        val shipWhen = input("np. dziś do 18:00")
        templateCard("Informacja o wysyłce",
            listOf("Kiedy nadasz paczkę" to shipWhen)
        ) { ReplyTemplates.shippingInfo(shipWhen.text.toString()) }

        if (isUnlocked()) {
            unlockStatusCard()?.let { addView(it) }
            val bundlePct = input("np. 10", numeric = true)
            templateCard("Rabat przy zestawie",
                listOf("Rabat %" to bundlePct)
            ) { ReplyTemplates.bundleDiscount(bundlePct.text.toString()) }

            // kalkulator rabatow na zestawy
            val bundleCard = card()
            bundleCard.addView(tv("Kalkulator rabatu na zestaw", 16f, textMain, bold = true)
                .apply { setPadding(0, 0, 0, dp(8)) })
            val pricesF = input("np. 45 + 69 + 30")
            val pctF = input("np. 10", numeric = true)
            val bundleResult = tv("", 15f, gold, bold = true)
            fun refreshBundle() {
                val prices = pricesF.text.toString().split("+", ",", ";")
                    .map { Fmt.parse(it) }.filter { it > 0 }
                val pct = Fmt.parse(pctF.text.toString())
                bundleResult.text = if (prices.isEmpty()) ""
                else "Suma ${Fmt.zl(prices.sum())} → po rabacie ${Fmt.pct(pct)}: " +
                    Fmt.zl(BundleCalc.totalAfterDiscount(prices, pct))
            }
            val bw = object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { refreshBundle() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            }
            pricesF.addTextChangedListener(bw); pctF.addTextChangedListener(bw)
            bundleCard.addView(tv("Ceny rzeczy (oddziel znakiem +)", 13f, textMuted, bold = true)
                .apply { setPadding(0, dp(4), 0, dp(4)) })
            bundleCard.addView(pricesF)
            bundleCard.addView(tv("Rabat %", 13f, textMuted, bold = true)
                .apply { setPadding(0, dp(4), 0, dp(4)) })
            bundleCard.addView(pctF)
            bundleCard.addView(bundleResult)
            addView(bundleCard)

            val details = input("np. Długość 68 cm, stan bardzo dobry, bez wad.", multiline = true)
            templateCard("Odpowiedź o wymiarach / stanie",
                listOf("Szczegóły" to details)
            ) { ReplyTemplates.sizeCondition(details.text.toString()) }
        } else {
            addView(unlockCard(
                "Wszystkie szablony + kalkulator zestawów",
                "Rozbudowane dane: szablon rabatu przy zestawie, odpowiedź o wymiarach/stanie " +
                    "oraz kalkulator rabatu na zestaw. Dwa podstawowe szablony powyżej " +
                    "zawsze działają za darmo."
            ))
        }

        addView(btn("Wróć", primary = false) { subScreen = null; render() })
    }

    // ------------------------------------------------------------ eksport / import (SAF)

    private var pendingExport: String? = null
    private val reqExportCsv = 101
    private val reqExportJson = 102
    private val reqImportJson = 103

    private fun exportCsv() {
        pendingExport = Exporter.toCsv(items)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/csv"
            putExtra(Intent.EXTRA_TITLE, "zyskflip-rzeczy.csv")
        }
        startActivityForResult(intent, reqExportCsv)
    }

    private fun exportBackup() {
        pendingExport = BackupJson.encode(items)
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "zyskflip-kopia.json")
        }
        startActivityForResult(intent, reqExportJson)
    }

    private fun importBackup() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, reqImportJson)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri: Uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        try {
            when (requestCode) {
                reqExportCsv, reqExportJson -> {
                    val text = pendingExport ?: return
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    }
                    toast("Zapisano plik")
                }
                reqImportJson -> {
                    val text = contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    } ?: return
                    val imported = BackupJson.decode(text)
                    if (imported == null) {
                        toast("Nie udało się odczytać pliku kopii")
                    } else {
                        AlertDialog.Builder(this)
                            .setTitle("Przywrócić kopię?")
                            .setMessage(
                                "Plik zawiera ${imported.size} rzeczy. " +
                                    "Zastąpią one obecny magazyn (${items.size} rzeczy)."
                            )
                            .setPositiveButton("Przywróć") { _, _ ->
                                items = imported.toMutableList()
                                saveItems(); render()
                                toast("Przywrócono ${imported.size} rzeczy")
                            }
                            .setNegativeButton("Anuluj", null)
                            .show()
                    }
                }
            }
        } catch (e: Exception) {
            toast("Błąd pliku: ${e.message ?: "nieznany"}")
        } finally {
            pendingExport = null
        }
    }
}
