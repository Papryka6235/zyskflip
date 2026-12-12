package pl.antoni.zyskflip

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max

/**
 * ZyskFlip v1.1 - pomocnik sprzedawcy Vinted (aplikacja nieoficjalna).
 * Redesign premium: czern/grafit + zloto (jak ikona Antoniego),
 * zielen tylko dla zysku. Bez logowania na Vinted, bez scrapingu i bez API
 * Vinted - wszystkie dane uzytkownik wpisuje recznie.
 */
class MainActivity : Activity() {

    // paleta premium dopasowana do ikony: czern/grafit + zloto
    private val bg = Color.parseColor("#07070B")
    private val surface = Color.parseColor("#15151F")
    private val surface2 = Color.parseColor("#1E1E2B")
    private val stroke = Color.parseColor("#2B2B3D")
    private val textMain = Color.parseColor("#F8F4E9")
    private val textMuted = Color.parseColor("#A9A5BC")
    private val gold = Color.parseColor("#E9B63F")
    private val goldLight = Color.parseColor("#F7D67C")
    private val goldDeep = Color.parseColor("#B8860B")
    private val inkOnGold = Color.parseColor("#1A1405")
    private val green = Color.parseColor("#2FD67B")
    private val greenDark = Color.parseColor("#14532D")
    private val red = Color.parseColor("#FB7185")
    private val amber = Color.parseColor("#FBBF24")
    private val blue = Color.parseColor("#7DD3FC")
    private val violet = Color.parseColor("#C4B5FD")

    private lateinit var content: FrameLayout
    private lateinit var navPill: FrameLayout
    private lateinit var navIndicator: View
    private var tab = 0 // 0 Pulpit, 1 Kalkulator, 2 Rzeczy, 3 Ogloszenie, 4 Wiecej
    private var subScreen: String? = null
    private var editingItem: Item? = null
    private var items: MutableList<Item> = mutableListOf()
    private var searchQuery = ""
    private var statusFilter: String? = null
    private var lastProfitShown = 0.0

    private val prefs by lazy { getSharedPreferences("zyskflip", Context.MODE_PRIVATE) }

    private fun animationsEnabled(): Boolean = try {
        Settings.Global.getFloat(contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    } catch (e: Exception) { true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadItems()
        val root = FrameLayout(this).apply { setBackgroundColor(bg) }
        content = FrameLayout(this)
        root.addView(content, FrameLayout.LayoutParams(-1, -1))
        navPill = buildNavPill()
        root.addView(navPill, FrameLayout.LayoutParams(-1, dp(72)).apply {
            gravity = Gravity.BOTTOM
            leftMargin = dp(16); rightMargin = dp(16); bottomMargin = dp(14)
        })
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            v.setPadding(bars.left, bars.top, bars.right, 0)
            (navPill.layoutParams as FrameLayout.LayoutParams).bottomMargin =
                dp(14) + bars.bottom
            navPill.requestLayout()
            insets
        }
        setContentView(root)
        rescheduleReminders()
        showTab(0)
        // Reklamy Start.io: zgoda UMP/RODO, potem inicjalizacja SDK i preload
        // formatow. Asynchronicznie, bez blokowania UI; brak reklamy/offline
        // nie wplywa na dzialanie aplikacji.
        StartIoRewardedProvider.ensureInit(this) {
            StartIoAds.preloadNative(this)
            StartIoAds.preloadInterstitial(this)
            render()
        }
    }

    /** Slot bannera Start.io (dol Pulpitu/Wiecej, nad nawigacja).
     *  Miejsce zarezerwowane w layoucie (stala wysokosc, UI nie skacze);
     *  zawartosc ukryta, dopoki reklama sie nie zaladuje. */
    private fun bannerSlot(): View {
        val slot = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, dp(72)).apply {
                topMargin = dp(6)
            }
        }
        val label = tv("REKLAMA", 9f, textMuted, bold = true).apply {
            letterSpacing = 0.18f
            gravity = Gravity.CENTER
            visibility = View.INVISIBLE
        }
        slot.addView(label)
        val holder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(50))
        }
        slot.addView(holder)
        val banner = StartIoAds.bannerView(this) {
            label.visibility = View.VISIBLE
            holder.visibility = View.VISIBLE
        }
        if (banner != null) {
            (banner.parent as? ViewGroup)?.removeView(banner)
            holder.addView(banner, FrameLayout.LayoutParams(dp(320), dp(50),
                Gravity.CENTER))
            if (StartIoAds.bannerLoaded) label.visibility = View.VISIBLE
            else holder.visibility = View.INVISIBLE
        }
        return slot
    }

    /** Karta reklamy native Start.io w liscie Rzeczy, oznaczona jako reklama
     *  i utrzymana w stylu kart aplikacji. */
    private fun nativeAdCard(ad: com.startapp.sdk.ads.nativead.NativeAdDetails): View {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(surface, 24, stroke)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(12) }
        }
        val bmp = ad.imageBitmap ?: ad.secondaryImageBitmap
        if (bmp != null) {
            c.addView(ImageView(this).apply {
                setImageBitmap(bmp)
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = LinearLayout.LayoutParams(dp(56), dp(56)).apply {
                    rightMargin = dp(12)
                }
            })
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }
        texts.addView(tv("REKLAMA", 9f, gold, bold = true).apply { letterSpacing = 0.18f })
        texts.addView(tv(ad.title ?: "Reklama", 15f, textMain, bold = true).apply {
            maxLines = 2
            setPadding(0, dp(2), 0, 0)
        })
        ad.description?.takeIf { it.isNotBlank() }?.let {
            texts.addView(tv(it, 12.5f, textMuted).apply {
                maxLines = 2
                setPadding(0, dp(2), 0, 0)
            })
        }
        c.addView(texts)
        ad.callToAction?.takeIf { it.isNotBlank() }?.let { cta ->
            c.addView(tv(cta, 13f, inkOnGold, bold = true).apply {
                background = goldGradient(14)
                setPadding(dp(12), dp(8), dp(12), dp(8))
                maxLines = 1
            })
        }
        ad.registerViewForInteraction(c)
        return c
    }

    /** Interstitial tylko po zakonczonej akcji (zapis rzeczy / kopiowanie),
     *  z limitami 1/5 min i 3/dzien (InterstitialCap). */
    private fun maybeInterstitialAfterAction() {
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!isFinishing && !isDestroyed) StartIoAds.maybeShowInterstitial(this)
        }, 700)
    }

    // ------------------------------------------------------------ nawigacja

    private fun showTab(t: Int) {
        tab = t
        subScreen = null
        editingItem = null
        render()
    }

    private fun render() {
        refreshNav()
        content.removeAllViews()
        val screen: View = when {
            subScreen == "formularz" -> itemFormScreen()
            subScreen == "statystyki" -> statsScreen()
            subScreen == "szablony" -> templatesScreen()
            subScreen == "prywatnosc" -> privacyScreen()
            subScreen == "ocena" -> offerScreen()
            tab == 0 -> dashboardScreen()
            tab == 1 -> calculatorScreen()
            tab == 2 -> itemsScreen()
            tab == 3 -> generatorScreen()
            else -> moreScreen()
        }
        content.addView(screen, FrameLayout.LayoutParams(-1, -1))
        if (animationsEnabled()) {
            screen.alpha = 0f
            screen.translationY = dp(14).toFloat()
            screen.animate().alpha(1f).translationY(0f).setDuration(240)
                .setInterpolator(DecelerateInterpolator()).start()
            animateCardsIn(screen)
        }
    }

    /** Kaskadowe wejscie kart ekranu (stagger). */
    private fun animateCardsIn(screen: View) {
        val scroll = screen as? ScrollView ?: return
        val col = scroll.getChildAt(0) as? LinearLayout ?: return
        for (i in 0 until col.childCount) {
            val child = col.getChildAt(i)
            child.alpha = 0f
            child.translationY = dp(18).toFloat()
            child.animate().alpha(1f).translationY(0f)
                .setStartDelay((i * 45).toLong().coerceAtMost(360))
                .setDuration(320).setInterpolator(DecelerateInterpolator()).start()
        }
    }

    private val navLabels = listOf("Pulpit", "Kalkulator", "Rzeczy", "Ogłoszenie", "Więcej")
    private val navIcons = listOf("home", "calc", "box", "pen", "dots")
    private val navIconViews = mutableListOf<IconView>()
    private val navLabelViews = mutableListOf<TextView>()

    private fun buildNavPill(): FrameLayout {
        val pill = FrameLayout(this).apply {
            background = rounded(Color.parseColor("#12121B"), 36, stroke)
            elevation = dp(10).toFloat()
        }
        navIndicator = View(this).apply {
            background = gradientDrawable(
                intArrayOf(Color.parseColor("#3A2C07"), Color.parseColor("#241B04")),
                28, goldDeep)
        }
        pill.addView(navIndicator, FrameLayout.LayoutParams(0, dp(56)).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            leftMargin = dp(8)
        })
        // Padding row = margines wskaznika, dzieki czemu srodek kazdej kolumny
        // (ikona + etykieta) pokrywa sie ze srodkiem slotu zlotego wskaznika.
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), 0, dp(8), 0)
        }
        navLabels.forEachIndexed { idx, label ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                contentDescription = label
                setOnClickListener { if (tab != idx || subScreen != null) showTab(idx) }
            }
            val icon = IconView(this, navIcons[idx], textMuted)
            val lab = tv(label, 10.5f, textMuted, bold = false).apply {
                gravity = Gravity.CENTER
                maxLines = 1
            }
            navIconViews += icon
            navLabelViews += lab
            col.addView(icon, LinearLayout.LayoutParams(dp(26), dp(26)))
            col.addView(lab)
            row.addView(col, LinearLayout.LayoutParams(0, -1, 1f))
        }
        pill.addView(row, FrameLayout.LayoutParams(-1, -1))
        pill.addOnLayoutChangeListener { _, l, _, r, _, _, _, _, _ ->
            positionNavIndicator(r - l, animate = false)
        }
        return pill
    }

    private fun positionNavIndicator(pillWidth: Int, animate: Boolean) {
        if (pillWidth <= 0) return
        val slot = (pillWidth - dp(16)) / 5
        val lp = navIndicator.layoutParams as FrameLayout.LayoutParams
        lp.width = slot
        navIndicator.layoutParams = lp
        val targetX = (dp(8) + slot * tab).toFloat()
        if (animate && animationsEnabled()) {
            navIndicator.animate().translationX(targetX).setDuration(280)
                .setInterpolator(DecelerateInterpolator()).start()
        } else {
            navIndicator.translationX = targetX
        }
    }

    private fun refreshNav() {
        if (!::navPill.isInitialized) return
        navLabels.indices.forEach { idx ->
            val active = tab == idx && subScreen == null
            navIconViews.getOrNull(idx)?.setIconColor(if (active) goldLight else textMuted)
            navLabelViews.getOrNull(idx)?.apply {
                setTextColor(if (active) textMain else textMuted)
                setTypeface(typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
            }
        }
        positionNavIndicator(navPill.width, animate = true)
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

    // ------------------------------------------------------------ ikony wektorowe

    /** Ikony rysowane wektorowo (Canvas/Path) - bez emoji jako ikon UI. */
    inner class IconView(context: Context, private val kind: String, color: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        fun setIconColor(c: Int) { paint.color = c; fill.color = c; invalidate() }

        // Srodek geometryczny glifu w siatce 24x24 (bounds lacznie z obrysem).
        // Czesc ikon nie jest symetryczna wzgledem (12,12) - przesuwamy caly
        // rysunek tak, aby srodek bounds ikony = srodek kontenera.
        private val glyphCenter: Pair<Float, Float> = when (kind) {
            "chart" -> 12.5f to 12f
            "chat" -> 12f to 12.75f
            "lock" -> 12f to 12.5f
            "truck" -> 12f to 13.2f
            "tag" -> 12f to 11.75f
            "spark" -> 12f to 11f
            "bell" -> 12f to 12.88f
            "star" -> 12f to 11.9f
            "share" -> 11.75f to 12f
            "search" -> 12.5f to 12.5f
            "flame" -> 12f to 11.5f
            else -> 12f to 12f
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val u = minOf(w, h) / 24f
            // Wysrodkowanie siatki 24x24 w widoku + korekta srodka glifu.
            canvas.translate(
                (w - 24f * u) / 2f + (12f - glyphCenter.first) * u,
                (h - 24f * u) / 2f + (12f - glyphCenter.second) * u
            )
            paint.strokeWidth = 1.9f * u
            fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                canvas.drawLine(x1 * u, y1 * u, x2 * u, y2 * u, paint)
            fun path(vararg pts: Float, close: Boolean = false) {
                val p = Path()
                p.moveTo(pts[0] * u, pts[1] * u)
                var i = 2
                while (i < pts.size) { p.lineTo(pts[i] * u, pts[i + 1] * u); i += 2 }
                if (close) p.close()
                canvas.drawPath(p, paint)
            }
            fun circle(cx: Float, cy: Float, r: Float, filled: Boolean = false) =
                canvas.drawCircle(cx * u, cy * u, r * u, if (filled) fill else paint)
            fun rrect(l: Float, t: Float, r: Float, b: Float, rad: Float, filled: Boolean = false) =
                canvas.drawRoundRect(RectF(l * u, t * u, r * u, b * u),
                    rad * u, rad * u, if (filled) fill else paint)
            when (kind) {
                "home" -> { path(4f, 11f, 12f, 4f, 20f, 11f); path(6.5f, 9.5f, 6.5f, 20f, 17.5f, 20f, 17.5f, 9.5f); rrect(10f, 14.5f, 14f, 20f, 1f) }
                "calc" -> {
                    rrect(5.5f, 3f, 18.5f, 21f, 2.5f); line(8.5f, 7f, 15.5f, 7f)
                    for (r in 0..2) for (c in 0..2)
                        circle(9f + c * 3f, 11.5f + r * 3.2f, 0.9f, filled = true)
                }
                "box" -> { path(4f, 8f, 12f, 4f, 20f, 8f, 20f, 16f, 12f, 20f, 4f, 16f, close = true); path(4f, 8f, 12f, 12f, 20f, 8f); line(12f, 12f, 12f, 20f) }
                "pen" -> { path(4f, 20f, 5f, 15.5f, 16.5f, 4f, 20f, 7.5f, 8.5f, 19f, close = true); line(14.5f, 6f, 18f, 9.5f) }
                "dots" -> { circle(5f, 12f, 1.6f, true); circle(12f, 12f, 1.6f, true); circle(19f, 12f, 1.6f, true) }
                "chart" -> { line(4f, 4f, 4f, 20f); line(4f, 20f, 21f, 20f); rrect(7f, 13f, 10f, 20f, 0.8f, true); rrect(12f, 9.5f, 15f, 20f, 0.8f, true); rrect(17f, 6f, 20f, 20f, 0.8f, true) }
                "chat" -> { rrect(3.5f, 5f, 20.5f, 16f, 3f); path(8f, 16f, 8f, 20.5f, 12.5f, 16f); line(7.5f, 9.5f, 16.5f, 9.5f); line(7.5f, 12.8f, 13.5f, 12.8f) }
                "lock" -> { rrect(5.5f, 10.5f, 18.5f, 20.5f, 2.5f); path(8.5f, 10.5f, 8.5f, 7.5f, 12f, 4.5f, 15.5f, 7.5f, 15.5f, 10.5f); circle(12f, 15.5f, 1.7f, true) }
                "check" -> path(4.5f, 12.5f, 9.5f, 17.5f, 19.5f, 6.5f)
                "truck" -> { rrect(2.5f, 6f, 14f, 16f, 1.5f); path(14f, 10f, 18f, 10f, 21.5f, 13.5f, 21.5f, 16f, 14f, 16f); circle(7f, 18.5f, 1.9f); circle(17.5f, 18.5f, 1.9f) }
                "tag" -> { path(4f, 4f, 12.5f, 4f, 20f, 11.5f, 12f, 19.5f, 4f, 11.5f, close = true); circle(8.5f, 8.5f, 1.6f, true) }
                "spark" -> { path(12f, 3f, 13.8f, 9.2f, 20f, 11f, 13.8f, 12.8f, 12f, 19f, 10.2f, 12.8f, 4f, 11f, 10.2f, 9.2f, close = true); circle(18.5f, 18f, 1.3f, true) }
                "shield" -> { path(12f, 3.5f, 19f, 6f, 19f, 12f, 12f, 20.5f, 5f, 12f, 5f, 6f, close = true); path(9f, 11.8f, 11.3f, 14f, 15.2f, 9.8f) }
                "download" -> { line(12f, 4f, 12f, 15f); path(7f, 10.5f, 12f, 15.5f, 17f, 10.5f); line(5f, 20f, 19f, 20f) }
                "trash" -> { line(4.5f, 6.5f, 19.5f, 6.5f); path(6.5f, 6.5f, 7.5f, 20f, 16.5f, 20f, 17.5f, 6.5f); path(9.5f, 6.5f, 10f, 4f, 14f, 4f, 14.5f, 6.5f) }
                "bell" -> { path(6f, 16.5f, 6f, 11f, 12f, 4.5f, 18f, 11f, 18f, 16.5f, close = true); line(4f, 19f, 20f, 19f); circle(12f, 21f, 1.2f, true) }
                "star" -> path(12f, 3.5f, 14.6f, 9.3f, 20.8f, 10f, 16.2f, 14.2f, 17.6f, 20.3f, 12f, 17.2f, 6.4f, 20.3f, 7.8f, 14.2f, 3.2f, 10f, 9.4f, 9.3f, close = true)
                "copy" -> { rrect(8.5f, 8.5f, 20f, 20f, 2f); path(15.5f, 8.5f, 15.5f, 6f, 13.5f, 4f, 6f, 4f, 4f, 6f, 4f, 15.5f, 6f, 17.5f, 8.5f, 17.5f) }
                "share" -> { circle(6f, 12f, 2.4f); circle(17.5f, 5.5f, 2.4f); circle(17.5f, 18.5f, 2.4f); line(8.2f, 10.8f, 15.3f, 6.7f); line(8.2f, 13.2f, 15.3f, 17.3f) }
                "plus" -> { line(12f, 5f, 12f, 19f); line(5f, 12f, 19f, 12f) }
                "search" -> { circle(10.5f, 10.5f, 6f); line(15.2f, 15.2f, 20.5f, 20.5f) }
                "wallet" -> { rrect(3.5f, 6f, 20.5f, 18f, 2.5f); path(3.5f, 9.5f, 17f, 9.5f); circle(16.8f, 14f, 1.4f, true) }
                "percent" -> { line(18.5f, 5f, 5.5f, 19f); circle(7.5f, 7.5f, 2.6f); circle(16.5f, 16.5f, 2.6f) }
                "clock" -> { circle(12f, 12f, 8.5f); path(12f, 7.5f, 12f, 12f, 15.5f, 14f) }
                "flame" -> path(12f, 3.5f, 15.5f, 8f, 17.5f, 11.5f, 17.5f, 15f, 14.8f, 19.5f, 9.2f, 19.5f, 6.5f, 15f, 6.5f, 11.5f, 9f, 8f, 12f, 3.5f, close = true)
                else -> circle(12f, 12f, 6f)
            }
        }
    }

    private fun icon(kind: String, color: Int, sizeDp: Int = 24): IconView =
        IconView(this, kind, color).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
        }

    // ------------------------------------------------------------ pomocnicze UI

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun dpF(v: Float): Float = v * resources.displayMetrics.density

    private fun tv(text: String, size: Float = 15f, color: Int = textMain,
                   bold: Boolean = false): TextView = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.18f)
        includeFontPadding = false
    }

    private fun rounded(color: Int, radius: Int = 24, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            setColor(color)
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun gradientDrawable(colors: IntArray, radius: Int = 24,
                                 strokeColor: Int? = null): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radius).toFloat()
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun goldGradient(radius: Int = 20): GradientDrawable =
        gradientDrawable(intArrayOf(goldLight, gold, Color.parseColor("#C9920E")), radius)

    private fun card(radius: Int = 26): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(surface, radius, stroke)
        setPadding(dp(18), dp(16), dp(18), dp(16))
        elevation = dp(3).toFloat()
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
    }

    private fun screenScroll(build: LinearLayout.() -> Unit): ScrollView {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(18), dp(18), dp(116))
        }
        col.build()
        return ScrollView(this).apply {
            setBackgroundColor(bg)
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(col, ViewGroup.LayoutParams(-1, -2))
        }
    }

    /** Naglowek ekranu: maly zloty nadtytul + duzy tytul. */
    private fun header(col: LinearLayout, title: String, subtitle: String? = null,
                       eyebrow: String = "ZYSKFLIP") {
        col.addView(tv(eyebrow, 11f, gold, bold = true).apply {
            letterSpacing = 0.22f
        })
        col.addView(tv(title, 30f, textMain, bold = true).apply {
            setPadding(0, dp(4), 0, 0)
        })
        if (subtitle != null) {
            col.addView(tv(subtitle, 14f, textMuted).apply {
                setPadding(0, dp(6), 0, dp(18))
            })
        } else {
            col.addView(View(this).apply {
                layoutParams = LinearLayout.LayoutParams(-1, dp(16))
            })
        }
    }

    private fun sectionTitle(col: LinearLayout, text: String) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(14), 0, dp(10))
        }
        r.addView(View(this).apply {
            background = goldGradient(3)
            layoutParams = LinearLayout.LayoutParams(dp(4), dp(18)).apply { rightMargin = dp(10) }
        })
        r.addView(tv(text, 17f, textMain, bold = true))
        col.addView(r)
    }

    private fun pressable(v: View) {
        v.setOnTouchListener { view, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> if (animationsEnabled())
                    view.animate().scaleX(0.975f).scaleY(0.975f).setDuration(90).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
            }
            false
        }
    }

    private fun btn(text: String, primary: Boolean = true, iconKind: String? = null,
                    onClick: () -> Unit): LinearLayout {
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = text
            background = if (primary) goldGradient(20) else rounded(surface2, 20, stroke)
            setPadding(dp(16), dp(15), dp(16), dp(15))
            minimumHeight = dp(52)
            elevation = if (primary) dp(4).toFloat() else 0f
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            setOnClickListener { onClick() }
        }
        if (iconKind != null) {
            b.addView(icon(iconKind, if (primary) inkOnGold else gold, 20).apply {
                (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(9)
            })
        }
        b.addView(tv(text, 15.5f, if (primary) inkOnGold else textMain, bold = true).apply {
            gravity = Gravity.CENTER
        })
        pressable(b)
        return b
    }

    private fun smallBtn(text: String, iconKind: String? = null,
                         onClick: () -> Unit): LinearLayout {
        val b = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            isClickable = true
            contentDescription = text
            background = rounded(surface2, 16, stroke)
            setPadding(dp(13), dp(10), dp(13), dp(10))
            minimumHeight = dp(44)
            setOnClickListener { onClick() }
        }
        if (iconKind != null) {
            b.addView(icon(iconKind, gold, 17).apply {
                (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(6)
            })
        }
        b.addView(tv(text, 13.5f, textMain, bold = true))
        pressable(b)
        return b
    }

    private fun input(hint: String, initial: String = "", numeric: Boolean = false,
                      multiline: Boolean = false): EditText = EditText(this).apply {
        this.hint = hint
        setText(initial)
        setHintTextColor(Color.parseColor("#6E6A82"))
        setTextColor(textMain)
        textSize = 16f
        background = rounded(surface2, 18, stroke)
        setPadding(dp(15), dp(13), dp(15), dp(13))
        minHeight = dp(52)
        inputType = when {
            multiline -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            numeric -> InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            else -> InputType.TYPE_CLASS_TEXT
        }
        if (multiline) { minLines = 3; gravity = Gravity.TOP }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
    }

    private fun labeled(col: LinearLayout, label: String, field: View) {
        col.addView(tv(label, 12.5f, textMuted, bold = true).apply {
            letterSpacing = 0.04f
            setPadding(dp(2), dp(6), 0, dp(5))
        })
        col.addView(field)
    }

    private fun labeledField(label: String, field: View): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv(label, 12.5f, textMuted, bold = true).apply {
                letterSpacing = 0.04f
                setPadding(dp(2), dp(6), 0, dp(5))
            })
            addView(field)
        }

    private fun spinner(options: List<String>, selected: String): Spinner {
        val sp = Spinner(this)
        val adapter = object : ArrayAdapter<String>(
            this, android.R.layout.simple_spinner_item, options
        ) {
            override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(pos, convertView, parent) as TextView
                v.setTextColor(textMain); v.textSize = 15.5f
                v.setPadding(dp(15), dp(13), dp(15), dp(13))
                return v
            }
            override fun getDropDownView(pos: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getDropDownView(pos, convertView, parent) as TextView
                v.setTextColor(Color.parseColor("#14141C")); v.textSize = 16f
                v.setPadding(dp(15), dp(13), dp(15), dp(13))
                return v
            }
        }
        sp.adapter = adapter
        val idx = options.indexOf(selected)
        if (idx >= 0) sp.setSelection(idx)
        sp.background = rounded(surface2, 18, stroke)
        sp.minimumHeight = dp(52)
        sp.layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        return sp
    }

    private fun row(vararg views: View, weights: List<Float>? = null): LinearLayout {
        val r = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        views.forEachIndexed { i, v ->
            val w = weights?.getOrNull(i) ?: 1f
            r.addView(v, LinearLayout.LayoutParams(0, -2, w).apply {
                if (i > 0) leftMargin = dp(10)
            })
        }
        r.layoutParams = LinearLayout.LayoutParams(-1, -2)
        return r
    }

    /** Kolorowy kafelek statystyki z ikona w zlotym/ kolorowym kole. */
    private fun statTile(label: String, value: String, iconKind: String,
                         accent: Int, valueColor: Int = textMain): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, 24, stroke)
            setPadding(dp(15), dp(14), dp(15), dp(14))
            elevation = dp(2).toFloat()
        }
        val iconWrap = FrameLayout(this).apply {
            background = rounded(Color.argb(38, Color.red(accent),
                Color.green(accent), Color.blue(accent)), 14)
            layoutParams = LinearLayout.LayoutParams(dp(38), dp(38))
        }
        // FrameLayout.LayoutParams z gravity CENTER - LinearLayout.LayoutParams
        // bylby przy konwersji pozbawiony gravity i ikona ladowala w rogu.
        iconWrap.addView(icon(iconKind, accent, 21),
            FrameLayout.LayoutParams(dp(21), dp(21), Gravity.CENTER))
        box.addView(iconWrap)
        box.addView(tv(value, 20f, valueColor, bold = true).apply {
            setPadding(0, dp(10), 0, dp(2))
        })
        box.addView(tv(label, 11.5f, textMuted, bold = true).apply {
            letterSpacing = 0.05f
        })
        return box
    }

    private fun chip(text: String, color: Int): TextView = tv(text, 11.5f, color, bold = true).apply {
        background = rounded(Color.argb(36, Color.red(color),
            Color.green(color), Color.blue(color)), 12,
            Color.argb(90, Color.red(color), Color.green(color), Color.blue(color)))
        setPadding(dp(10), dp(5), dp(10), dp(5))
        maxLines = 1
    }

    /** Pasek postepu (termin wysylki / zaleganie). */
    inner class ProgressBarView(context: Context, private val fraction: Float,
                                private val color: Int) : View(context) {
        private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = surface2 }
        private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        override fun onDraw(canvas: Canvas) {
            val r = height / 2f
            canvas.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), r, r, track)
            val w = (width * fraction.coerceIn(0f, 1f)).coerceAtLeast(height.toFloat())
            canvas.drawRoundRect(RectF(0f, 0f, w, height.toFloat()), r, r, bar)
        }
    }

    private fun progressBar(fraction: Float, color: Int): ProgressBarView =
        ProgressBarView(this, fraction, color).apply {
            layoutParams = LinearLayout.LayoutParams(-1, dp(7)).apply {
                topMargin = dp(8)
            }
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
        maybeInterstitialAfterAction()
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

    /** Atrakcyjna karta zablokowanej sekcji: zlota ramka, klodka, opis nagrody. */
    private fun unlockCard(title: String, preview: String): LinearLayout {
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradientDrawable(
                intArrayOf(Color.parseColor("#241B04"), Color.parseColor("#15151F")),
                26, goldDeep)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            elevation = dp(4).toFloat()
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val lockWrap = FrameLayout(this).apply {
            background = goldGradient(16)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                rightMargin = dp(12)
            }
        }
        lockWrap.addView(icon("lock", inkOnGold, 24),
            FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        head.addView(lockWrap)
        val headTexts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        headTexts.addView(tv("ROZBUDOWANE DANE", 10.5f, gold, bold = true).apply {
            letterSpacing = 0.18f
        })
        headTexts.addView(tv(title, 17f, textMain, bold = true).apply {
            setPadding(0, dp(2), 0, 0)
        })
        head.addView(headTexts, LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(chip("24 h", goldLight))
        c.addView(head)
        c.addView(tv(preview, 14f, textMuted).apply { setPadding(0, dp(12), 0, dp(14)) })
        c.addView(btn("Obejrzyj reklamę i odblokuj na 24 godziny", iconKind = "spark") {
            requestUnlock()
        })
        c.addView(tv(
            "Jedna reklama z nagrodą odblokowuje wszystkie rozbudowane dane na 24 godziny. " +
                "Klasyczne dane działają zawsze za darmo, a Twoje rzeczy nigdy nie znikają.",
            12f, textMuted
        ))
        return c
    }

    /** Pasek statusu odblokowania z licznikiem czasu. */
    private fun unlockStatusCard(): LinearLayout? {
        if (!isUnlocked()) return null
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = gradientDrawable(
                intArrayOf(Color.parseColor("#2A2008"), Color.parseColor("#17150C")),
                22, goldDeep)
            setPadding(dp(16), dp(13), dp(16), dp(13))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
        c.addView(icon("check", goldLight, 22).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(10)
        })
        c.addView(tv(Unlock.remainingLabel(unlockUntil), 14.5f, goldLight, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f))
        val frac = (Unlock.remainingMs(unlockUntil).toFloat() / Unlock.DURATION_MS)
        c.addView(chip("${(frac * 100).toInt()}%", goldLight))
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
        rescheduleReminders()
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

    // ------------------------------------------------------------ wykresy

    /** Slupkowy wykres zysku (hero + statystyki), rysowany w kodzie. */
    inner class BarChartView(context: Context, private val compact: Boolean = false) : View(context) {
        var data: List<Pair<String, Double>> = emptyList()
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMuted; textAlign = Paint.Align.CENTER
        }
        private val valPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMain; textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (data.isEmpty()) return
            val density = resources.displayMetrics.density
            textPaint.textSize = 11f * density
            valPaint.textSize = (if (compact) 10.5f else 11.5f) * density
            val maxAbs = max(1.0, data.maxOf { abs(it.second) })
            val slotW = width.toFloat() / data.size
            val labelH = 18f * density
            val valueH = 16f * density
            val chartH = height - labelH - valueH
            val zeroY = valueH + chartH * 0.86f
            // linia zera
            val zeroPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = stroke }
            canvas.drawRect(0f, zeroY, width.toFloat(), zeroY + density, zeroPaint)
            data.forEachIndexed { idx, (label, value) ->
                val cx = slotW * idx + slotW / 2
                val barW = slotW * 0.52f
                val h = (abs(value) / maxAbs * (chartH * 0.80f)).toFloat()
                    .coerceAtLeast(3f * density)
                val top = if (value >= 0) zeroY - h else zeroY
                val bottom = if (value >= 0) zeroY else zeroY + h
                barPaint.shader = LinearGradient(0f, top, 0f, bottom,
                    if (value >= 0) goldLight else red,
                    if (value >= 0) goldDeep else Color.parseColor("#9F1239"),
                    Shader.TileMode.CLAMP)
                canvas.drawRoundRect(RectF(cx - barW / 2, top, cx + barW / 2, bottom),
                    6f * density, 6f * density, barPaint)
                if (!compact || data.size <= 6) {
                    canvas.drawText(Fmt.zl(value).removeSuffix(" zł"), cx,
                        if (value >= 0) top - 5f * density else bottom + 13f * density, valPaint)
                }
                canvas.drawText(label, cx, height - 4f * density, textPaint)
            }
        }
    }

    /** Ilustracja pustego stanu: zlota metka + wozek, rysowana w kodzie. */
    inner class EmptyArtView(context: Context) : View(context) {
        private val goldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = textMain; style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        override fun onDraw(canvas: Canvas) {
            val u = minOf(width, height) / 120f
            val ox = (width - 120f * u) / 2; val oy = (height - 120f * u) / 2
            fun x(v: Float) = ox + v * u
            fun y(v: Float) = oy + v * u
            // metka
            goldPaint.shader = LinearGradient(x(15f), y(15f), x(85f), y(85f),
                goldLight, goldDeep, Shader.TileMode.CLAMP)
            val tag = Path().apply {
                moveTo(x(28f), y(18f)); lineTo(x(62f), y(18f)); lineTo(x(92f), y(48f))
                lineTo(x(58f), y(82f)); lineTo(x(28f), y(52f)); close()
            }
            canvas.drawPath(tag, goldPaint)
            val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
            canvas.drawCircle(x(56f), y(30f), 5.5f * u, hole)
            // strzalka wzrostu
            linePaint.color = green; linePaint.strokeWidth = 5f * u
            val arrow = Path().apply {
                moveTo(x(38f), y(78f)); lineTo(x(58f), y(62f))
                lineTo(x(68f), y(68f)); lineTo(x(90f), y(44f))
            }
            canvas.drawPath(arrow, linePaint)
            val head = Path().apply {
                moveTo(x(76f), y(42f)); lineTo(x(92f), y(42f)); lineTo(x(92f), y(58f)); close()
            }
            goldPaint.shader = null; goldPaint.color = green
            canvas.drawPath(head, goldPaint)
            // wozek
            linePaint.color = textMain; linePaint.strokeWidth = 4.5f * u
            val cart = Path().apply {
                moveTo(x(34f), y(88f)); lineTo(x(44f), y(88f)); lineTo(x(50f), y(104f))
                lineTo(x(88f), y(104f))
            }
            canvas.drawPath(cart, linePaint)
            val wheel = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textMain }
            canvas.drawCircle(x(54f), y(112f), 4.5f * u, wheel)
            canvas.drawCircle(x(82f), y(112f), 4.5f * u, wheel)
        }
    }

    // ------------------------------------------------------------ Pulpit

    private fun dashboardScreen(): View = screenScroll {
        header(this, "Cześć, sprzedawco", "Twój zysk, terminy wysyłki i zalegające ogłoszenia w jednym miejscu.")
        unlockStatusCard()?.let { addView(it) }
        if (items.isEmpty()) {
            val c = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = gradientDrawable(
                    intArrayOf(Color.parseColor("#241B04"), surface), 28, goldDeep)
                setPadding(dp(22), dp(20), dp(22), dp(20))
                elevation = dp(4).toFloat()
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
            }
            c.addView(EmptyArtView(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(150), dp(150))
            })
            c.addView(tv("Zacznij zarabiać na szafie", 21f, textMain, bold = true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(8), 0, dp(6))
            })
            c.addView(tv(
                "Dodaj pierwszą rzecz albo policz zysk w kalkulatorze. " +
                    "Na Vinted sprzedający nie płaci prowizji — dostajesz 100% swojej ceny.",
                14f, textMuted
            ).apply {
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(16))
            })
            c.addView(btn("Dodaj rzecz", iconKind = "plus") {
                editingItem = null; subScreen = "formularz"; render()
            })
            c.addView(btn("Wczytaj przykładowe dane", primary = false, iconKind = "spark") {
                items.addAll(sampleItems()); saveItems(); render()
                toast("Wczytano przykładowe dane (oznaczone, możesz je usunąć)")
            })
            addView(c)
        } else {
            val stats = StatsCalc.compute(items)
            val monthProfit = StatsCalc.profitThisMonth(items)

            // hero-karta zysku miesiaca z mini wykresem
            val hero = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = gradientDrawable(
                    intArrayOf(Color.parseColor("#33270A"),
                        Color.parseColor("#17130A"), Color.parseColor("#101018")),
                    28, goldDeep)
                setPadding(dp(20), dp(18), dp(20), dp(16))
                elevation = dp(6).toFloat()
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
            }
            val heroTop = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            heroTop.addView(tv("ZYSK W TYM MIESIĄCU", 11f, gold, bold = true).apply {
                letterSpacing = 0.16f
            }, LinearLayout.LayoutParams(0, -2, 1f))
            heroTop.addView(chip("0 zł prowizji", green))
            hero.addView(heroTop)
            hero.addView(tv(Fmt.zl(monthProfit), 40f,
                if (monthProfit >= 0) goldLight else red, bold = true).apply {
                setPadding(0, dp(6), 0, dp(2))
            })
            hero.addView(tv(
                "Zysk zrealizowany łącznie: ${Fmt.zl(stats.realizedProfit)} • " +
                    "przewidywany z wystawionych: ${Fmt.zl(stats.expectedProfit)}",
                13f, textMuted
            ))
            if (stats.profitByMonth.isNotEmpty()) {
                val chart = BarChartView(this@MainActivity, compact = true).apply {
                    data = stats.profitByMonth.map { Fmt.monthLabel(it.first) to it.second }
                    layoutParams = LinearLayout.LayoutParams(-1, dp(128)).apply {
                        topMargin = dp(12)
                    }
                }
                hero.addView(chart)
            }
            addView(hero)

            addView(row(
                statTile("WYSTAWIONE", stats.listedCount.toString(), "tag", gold),
                statTile("DO WYSYŁKI", stats.toShipCount.toString(), "truck",
                    if (stats.toShipCount > 0) amber else textMuted,
                    if (stats.toShipCount > 0) amber else textMain)
            ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
            addView(row(
                statTile("ZAINWESTOWANE", Fmt.zl(stats.invested), "wallet", blue),
                statTile("PRZEWIDYWANY ZYSK", Fmt.zl(stats.expectedProfit), "chart",
                    green, profitColor(stats.expectedProfit))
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
        }
        sectionTitle(this, "Szybkie akcje")
        addView(row(
            smallBtn("Policz zysk", "calc") { showTab(1) },
            smallBtn("Oceń ofertę", "percent") { subScreen = "ocena"; render() }
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
        addView(row(
            smallBtn("Dodaj rzecz", "plus") {
                editingItem = null; subScreen = "formularz"; render()
            },
            smallBtn("Ogłoszenie", "pen") { showTab(3) }
        ))
        addView(bannerSlot())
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

    private fun sliderRow(label: String, maxVal: Int, initial: Double,
                          onChange: (Double) -> Unit): LinearLayout {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val valueLabel = tv("$label: ${Fmt.zl(initial)}", 13f, goldLight, bold = true)
        wrap.addView(valueLabel)
        val seek = SeekBar(this).apply {
            max = maxVal
            progress = initial.toInt().coerceIn(0, maxVal)
            progressTintList = android.content.res.ColorStateList.valueOf(gold)
            thumbTintList = android.content.res.ColorStateList.valueOf(goldLight)
            minimumHeight = dp(48)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, p: Int, fromUser: Boolean) {
                    if (fromUser) {
                        valueLabel.text = "$label: ${Fmt.zl(p.toDouble())}"
                        onChange(p.toDouble())
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        }
        wrap.addView(seek)
        return wrap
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

        val resultCard = card(28)
        val negoCard = card()
        val suggestCard = card()
        val profitView = tv(Fmt.zl(0.0), 38f, green, bold = true)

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

        fun line(parent: LinearLayout, label: String, value: String,
                 color: Int = textMain, bold: Boolean = false) {
            val r = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            r.addView(tv(label, 14f, textMuted), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(tv(value, 15f, color, bold))
            r.setPadding(0, dp(4), 0, dp(4))
            parent.addView(r)
        }

        fun animateProfit(target: Double) {
            if (!animationsEnabled() || abs(target - lastProfitShown) < 0.01) {
                profitView.text = Fmt.zl(target)
                lastProfitShown = target
                return
            }
            val from = lastProfitShown
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 380
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    val f = it.animatedValue as Float
                    profitView.text = Fmt.zl(from + (target - from) * f)
                }
                start()
            }
            lastProfitShown = target
        }

        fun refresh() {
            prefs.edit()
                .putString("calc_feepct", feePctF.text.toString())
                .putString("calc_feefixed", feeFixedF.text.toString())
                .apply()
            val inp = currentInput()
            val r = Calc.compute(inp)
            val target = Fmt.parse(targetF.text.toString())

            resultCard.background = gradientDrawable(
                intArrayOf(Color.parseColor("#241B04"), surface), 28,
                if (r.profit > 0) goldDeep else stroke)
            resultCard.removeAllViews()
            val head = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(tv("ZYSK NA CZYSTO", 11f, gold, bold = true).apply {
                letterSpacing = 0.16f
            }, LinearLayout.LayoutParams(0, -2, 1f))
            head.addView(chip(r.verdict,
                when {
                    r.profit <= 0 -> red
                    r.verdict == "Dobry flip" -> green
                    r.verdict == "OK" -> goldLight
                    else -> amber
                }))
            resultCard.addView(head)
            profitView.setTextColor(profitColor(r.profit))
            if (profitView.parent != null) (profitView.parent as ViewGroup).removeView(profitView)
            profitView.setPadding(0, dp(6), 0, dp(8))
            resultCard.addView(profitView)
            animateProfit(r.profit)
            line(resultCard, "Dostajesz z Vinted (100% ceny)", Fmt.zl(max(0.0, inp.sellPrice)))
            line(resultCard, "Cena zakupu", "-" + Fmt.zl(max(0.0, inp.buyPrice)))
            line(resultCard, "Koszty własne", "-" + Fmt.zl(r.ownCosts))
            if (inp.promotion > 0) line(resultCard, "Podbicie / Ekspozycja", "-" + Fmt.zl(inp.promotion))
            line(resultCard, "Marża (zysk / cena)", r.marginPct?.let { Fmt.pct(it) } ?: "—")
            line(resultCard, "ROI (zysk / zakup)",
                r.roiPct?.let { Fmt.pct(it) } ?: "— (zakup 0 zł)")
            if (target > 0 && isUnlocked()) {
                line(resultCard, "Cena min. dla zysku ${Fmt.zl(target)}",
                    Fmt.zl(Calc.minPriceForProfit(inp, target)), goldLight, bold = true)
                line(resultCard, "Maks. cena zakupu dla tego zysku",
                    Fmt.zl(Calc.maxBuyPrice(inp, target)))
            }
            resultCard.addView(tv("Ile zapłaci kupujący (tego nie płacisz Ty):", 13f, textMuted, bold = true)
                .apply { setPadding(0, dp(12), 0, dp(2)) })
            line(resultCard, "Cena rzeczy", Fmt.zl(max(0.0, inp.sellPrice)))
            line(resultCard, "Opłata Vinted (zwykle 5% + 2,90 zł)", Fmt.zl(r.buyerFee))
            line(resultCard, "Wysyłka", Fmt.zl(max(0.0, inp.shipping)))
            line(resultCard, "Razem kupujący", Fmt.zl(r.buyerTotal), goldLight, bold = true)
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
                        Fmt.zl(Calc.listingWithBuffer(want, buf)), goldLight, bold = true)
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

        val priceCard = card()
        priceCard.addView(tv("Ceny", 17f, textMain, bold = true).apply {
            setPadding(0, 0, 0, dp(8))
        })
        priceCard.addView(sliderRow("Cena sprzedaży", 500,
            Fmt.parse(sellF.text.toString())) { v ->
            sellF.setText(numStr(v))
        })
        labeled(priceCard, "Cena sprzedaży / wystawienia (zł)", sellF)
        priceCard.addView(sliderRow("Cena zakupu", 300,
            Fmt.parse(buyF.text.toString())) { v ->
            buyF.setText(numStr(v))
        })
        labeled(priceCard, "Cena zakupu (zł)", buyF)
        addView(priceCard)

        val costCard = card()
        costCard.addView(tv("Koszty własne", 17f, textMain, bold = true).apply {
            setPadding(0, 0, 0, dp(4))
        })
        costCard.addView(row(
            labeledField("Pranie (zł)", washF),
            labeledField("Naprawa (zł)", repairF)
        ))
        costCard.addView(row(
            labeledField("Pakowanie (zł)", packF),
            labeledField("Dojazd (zł)", travelF)
        ))
        labeled(costCard, "Podbicie / Ekspozycja szafy (zł, opcjonalnie)", promoF)
        addView(costCard)

        addView(resultCard)

        sectionTitle(this, "Koszt po stronie kupującego")
        labeled(this, "Wysyłka płacona przez kupującego (zł)", shipF)
        addView(row(
            labeledField("Opłata Vinted %", feePctF),
            labeledField("Opłata stała (zł)", feeFixedF)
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

        addView(btn("Zapisz jako rzecz w magazynie", primary = false, iconKind = "box") {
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

    // ------------------------------------------------------------ Ocena oferty (v1.1)

    private fun offerScreen(): View = screenScroll {
        header(this, "Ocena oferty",
            "Znalazłeś rzecz na Vinted? Wpisz jej cenę i cenę sklepową — " +
                "policzymy, czy odsprzedaż się opłaca. Dane wpisujesz ręcznie, " +
                "aplikacja niczego nie pobiera z Vinted.",
            eyebrow = "CZY TO SIĘ OPŁACA?")
        val nameF = input("np. Kurtka jeansowa Reserved")
        val offerF = input("np. 40", numeric = true)
        val shopF = input("np. 199", numeric = true)
        val condSp = spinner(Conditions.ALL, "Bardzo dobry")
        val costsF = input("np. 5 (pranie, pakowanie, dojazd)", numeric = true)
        val targetF = input("np. 30", "30", numeric = true)
        val resultCard = card(28)

        fun refresh() {
            val r = OfferEval.evaluate(
                offerPrice = Fmt.parse(offerF.text.toString()),
                shopPrice = Fmt.parse(shopF.text.toString()),
                condition = condSp.selectedItem.toString(),
                costs = Fmt.parse(costsF.text.toString()),
                targetProfit = Fmt.parse(targetF.text.toString())
            )
            val verdictColor = when (r.verdict) {
                "Mega okazja" -> green
                "Dobra cena" -> goldLight
                "Słaby interes" -> red
                else -> textMuted
            }
            resultCard.background = gradientDrawable(
                intArrayOf(Color.parseColor("#241B04"), surface), 28,
                if (r.verdict == "Mega okazja") greenDark else goldDeep)
            resultCard.removeAllViews()
            val head = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(icon("percent", verdictColor, 26).apply {
                (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(10)
            })
            head.addView(tv(r.verdict, 22f, verdictColor, bold = true),
                LinearLayout.LayoutParams(0, -2, 1f))
            r.discountPct?.let { head.addView(chip("-${Fmt.pct(it)} vs sklep", goldLight)) }
            resultCard.addView(head)
            resultCard.addView(tv("Zysk z odsprzedaży (szacunkowo)", 12f, textMuted, bold = true)
                .apply { setPadding(0, dp(14), 0, dp(2)) })
            resultCard.addView(tv(Fmt.zl(r.profit), 36f, profitColor(r.profit), bold = true))
            fun line(label: String, value: String, color: Int = textMain, bold: Boolean = false) {
                val rowL = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                rowL.addView(tv(label, 14f, textMuted), LinearLayout.LayoutParams(0, -2, 1f))
                rowL.addView(tv(value, 15f, color, bold))
                rowL.setPadding(0, dp(4), 0, dp(4))
                resultCard.addView(rowL)
            }
            line("Sugerowana cena odsprzedaży",
                "${Fmt.zl(r.suggestedLow)} – ${Fmt.zl(r.suggestedHigh)}", goldLight, bold = true)
            line("ROI (zysk / cena oferty)", r.roiPct?.let { Fmt.pct(it) } ?: "—")
            line("Maks. cena zakupu dla docelowego zysku", Fmt.zl(r.maxBuyPrice))
            resultCard.addView(tv(
                "Szacunek na podstawie podpowiedzi cenowej Vinted dla stanu rzeczy. " +
                    "Prawdziwa cena zależy od marki, rozmiaru i popytu.",
                12f, textMuted
            ).apply { setPadding(0, dp(10), 0, 0) })
        }
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        listOf(offerF, shopF, costsF, targetF).forEach { it.addTextChangedListener(watcher) }
        condSp.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) = refresh()
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        labeled(this, "Nazwa rzeczy (opcjonalnie)", nameF)
        addView(row(
            labeledField("Cena oferty (zł)", offerF),
            labeledField("Cena sklepowa (zł)", shopF)
        ))
        labeled(this, "Stan rzeczy", condSp)
        addView(row(
            labeledField("Twoje koszty (zł)", costsF),
            labeledField("Docelowy zysk (zł)", targetF)
        ))
        addView(resultCard)
        addView(btn("Zapisz do magazynu jako „Do przygotowania”", iconKind = "box") {
            val r = OfferEval.evaluate(
                Fmt.parse(offerF.text.toString()), Fmt.parse(shopF.text.toString()),
                condSp.selectedItem.toString(), Fmt.parse(costsF.text.toString()),
                Fmt.parse(targetF.text.toString())
            )
            editingItem = Item(
                name = nameF.text.toString().trim(),
                buyPrice = Fmt.parse(offerF.text.toString()),
                costs = Fmt.parse(costsF.text.toString()),
                listPrice = r.suggestedMid,
                condition = condSp.selectedItem.toString(),
                notes = "Ocena oferty: ${r.verdict}, cena sklepowa " +
                    Fmt.zl(Fmt.parse(shopF.text.toString()))
            )
            subScreen = "formularz"
            render()
        })
        addView(btn("Wróć", primary = false) { subScreen = null; render() })
        refresh()
    }

    // ------------------------------------------------------------ Rzeczy

    private fun statusColor(status: String): Int = when (status) {
        Status.PREPARE -> violet
        Status.LISTED -> goldLight
        Status.SOLD_SHIP -> amber
        Status.SENT -> blue
        Status.DONE -> green
        else -> textMuted
    }

    private fun itemCard(item: Item): LinearLayout {
        val c = card(24)
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleText = listOf(item.brand, item.name).filter { it.isNotBlank() }
            .joinToString(" ").ifBlank { "Bez nazwy" }
        titleRow.addView(tv(titleText, 16.5f, textMain, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f))
        titleRow.addView(tv(Fmt.zl(item.profit), 16.5f, profitColor(item.profit), bold = true))
        c.addView(titleRow)

        val chipRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(9), 0, dp(9))
        }
        chipRow.addView(chip(item.status, statusColor(item.status)).apply {
            (layoutParams as? LinearLayout.LayoutParams)?.rightMargin = dp(7)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(7) }
        })
        if (item.size.isNotBlank()) chipRow.addView(chip("rozmiar ${item.size}", textMuted).apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(7) }
        })
        chipRow.addView(chip(item.condition, textMuted).apply {
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(7) }
        })
        if (item.sample) chipRow.addView(chip("PRZYKŁAD", violet))
        c.addView(chipRow)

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
                    left < 0 -> "Po terminie nadania! Termin był $dl"
                    left == 0 -> "Nadaj dziś! Termin nadania: $dl"
                    left == 1 -> "Został 1 dzień na nadanie (do $dl)"
                    else -> "Zostało $left dni na nadanie (do $dl)"
                }
                val urgent = left <= 1
                val msgRow = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(9), 0, 0)
                }
                msgRow.addView(icon("truck", if (urgent) red else amber, 19).apply {
                    (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(7)
                })
                msgRow.addView(tv(msg, 14f, if (urgent) red else amber, bold = true))
                c.addView(msgRow)
                // pasek: ile z 5 dni roboczych minelo (szacunek kalendarzowy)
                val total = (ShipDeadline.deadline(item.soldAt) - item.soldAt).coerceAtLeast(1)
                val elapsed = (System.currentTimeMillis() - item.soldAt).coerceAtLeast(0)
                c.addView(progressBar(elapsed.toFloat() / total,
                    if (urgent) red else amber))
            }
            item.isStale30() -> {
                c.addView(tv(
                    "Wystawione ${item.daysListed()} dni — rozważ obniżkę lub Podbicie",
                    14f, red, bold = true).apply { setPadding(0, dp(9), 0, 0) })
                c.addView(progressBar(1f, red))
            }
            item.isStale14() -> {
                c.addView(tv(
                    "Wystawione ${item.daysListed()} dni — rozważ obniżkę lub Podbicie",
                    14f, amber, bold = true).apply { setPadding(0, dp(9), 0, 0) })
                c.addView(progressBar(item.daysListed() / 30f, amber))
            }
            item.status == Status.LISTED && item.listedAt > 0 -> {
                c.addView(tv("Wystawione ${item.daysListed()} dni temu", 13f, textMuted)
                    .apply { setPadding(0, dp(9), 0, 0) })
                c.addView(progressBar(item.daysListed() / 30f, gold))
            }
        }
        c.isClickable = true
        c.setOnClickListener { itemActions(item) }
        pressable(c)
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
                .setTitle("Kalkulator obniżki — rozbudowane dane")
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
                    val root = content.getChildAt(0) as? ScrollView
                    val col = root?.getChildAt(0) as? LinearLayout
                    (col?.getChildAt(3) as? EditText)?.let {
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
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
        fun filterChip(label: String, value: String?) {
            val active = statusFilter == value
            val b = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                isClickable = true
                contentDescription = label
                background = if (active) goldGradient(18) else rounded(surface2, 18, stroke)
                setPadding(dp(15), dp(10), dp(15), dp(10))
                minimumHeight = dp(44)
                layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
                setOnClickListener { statusFilter = value; render() }
            }
            b.addView(tv(label, 13.5f, if (active) inkOnGold else textMain, bold = true))
            pressable(b)
            chips.addView(b)
        }
        filterChip("Wszystkie", null)
        for (s in Status.ALL) filterChip(s, s)
        chipScroll.addView(chips)
        addView(chipScroll)

        addView(btn("Dodaj rzecz", iconKind = "plus") {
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
            val c = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = rounded(surface, 26, stroke)
                setPadding(dp(22), dp(18), dp(22), dp(20))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
            }
            c.addView(EmptyArtView(this@MainActivity).apply {
                layoutParams = LinearLayout.LayoutParams(dp(120), dp(120))
            })
            c.addView(tv(
                if (items.isEmpty()) "Magazyn jest pusty"
                else "Brak rzeczy dla tego filtra",
                17f, textMain, bold = true
            ).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, dp(4)) })
            c.addView(tv(
                if (items.isEmpty()) "Dodaj pierwszą rzecz przyciskiem powyżej i pilnuj jej zysku."
                else "Zmień filtr albo wyszukiwanie.",
                13.5f, textMuted
            ).apply { gravity = Gravity.CENTER })
            addView(c)
        } else {
            var nativeIndex = 0
            filtered.forEachIndexed { idx, item ->
                addView(itemCard(item))
                // Reklama native co 4 pozycje, tylko przy dluzszej liscie
                // i gdy reklama jest juz zaladowana (bez skakania UI).
                if (AdsConfig.STARTIO_NATIVE_ENABLED && filtered.size >= 5 &&
                    (idx + 1) % 4 == 0 && idx < filtered.lastIndex) {
                    StartIoAds.nativeAd(nativeIndex)?.let { ad ->
                        addView(nativeAdCard(ad))
                        nativeIndex++
                    }
                }
            }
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

        val basic = card()
        basic.addView(tv("Rzecz", 17f, textMain, bold = true).apply { setPadding(0, 0, 0, dp(4)) })
        labeled(basic, "Nazwa *", nameF)
        labeled(basic, "Marka", brandF)
        labeled(basic, "Kategoria", catSp)
        basic.addView(row(
            labeledField("Rozmiar", sizeF),
            labeledField("Kolor", colorF)
        ))
        labeled(basic, "Stan", condSp)
        addView(basic)

        val money = card()
        money.addView(tv("Pieniądze", 17f, textMain, bold = true).apply { setPadding(0, 0, 0, dp(4)) })
        money.addView(row(
            labeledField("Cena zakupu (zł)", buyF),
            labeledField("Koszty własne (zł)", costsF)
        ))
        labeled(money, "Podbicie / Ekspozycja (zł)", promoF)
        money.addView(row(
            labeledField("Cena wystawienia (zł)", listF),
            labeledField("Cena sprzedaży (zł)", sellF)
        ))
        addView(money)

        val rest = card()
        rest.addView(tv("Status i paczka", 17f, textMain, bold = true).apply { setPadding(0, 0, 0, dp(4)) })
        labeled(rest, "Status", statusSp)
        labeled(rest, "Rozmiar paczki", parcelSp)
        labeled(rest, "Notatki", notesF)
        addView(rest)

        addView(btn("Zapisz rzecz", iconKind = "check") {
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
            maybeInterstitialAfterAction()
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
        val progress = tv("", 13f, goldLight, bold = true)
        val barHolder = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun updateProgress() {
            progress.text = "Postęp: ${done.size}/${entries.size}"
            barHolder.removeAllViews()
            barHolder.addView(progressBar(
                if (entries.isEmpty()) 0f else done.size.toFloat() / entries.size,
                if (done.size == entries.size) green else gold))
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(tv(title, 17f, textMain, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(progress)
        c.addView(head)
        c.addView(barHolder)
        entries.forEachIndexed { idx, label ->
            val cb = CheckBox(this).apply {
                text = label
                textSize = 14.5f
                setTextColor(textMain)
                isChecked = idx in done
                buttonTintList = android.content.res.ColorStateList.valueOf(gold)
                setPadding(0, dp(7), 0, dp(7))
                minHeight = dp(48)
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

        val resultCard = card(28)
        resultCard.visibility = View.GONE

        val form = card()
        form.addView(tv("Dane rzeczy", 17f, textMain, bold = true).apply { setPadding(0, 0, 0, dp(4)) })
        labeled(form, "Marka", brandF)
        labeled(form, "Nazwa / model *", nameF)
        labeled(form, "Kategoria", catSp)
        form.addView(row(
            labeledField("Rozmiar", sizeF),
            labeledField("Kolor", colorF)
        ))
        labeled(form, "Stan", condSp)
        labeled(form, "Materiał / skład", materialF)
        labeled(form, "Wymiary", dimsF)
        labeled(form, "Wady (uczciwie — to chroni przed zwrotem)", flawsF)
        labeled(form, "Powód sprzedaży", reasonF)
        labeled(form, "Rozmiar paczki", parcelSp)
        addView(form)

        addView(btn("Generuj ogłoszenie", iconKind = "spark") {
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
            resultCard.background = gradientDrawable(
                intArrayOf(Color.parseColor("#241B04"), surface), 28, goldDeep)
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
                r.addView(tv(t, 14.5f, textMain), LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(chip("${t.length} zn.", textMuted).apply {
                    layoutParams = LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) }
                })
                r.addView(smallBtn("Kopiuj", "copy") { copyText("Tytuł", t) })
                resultCard.addView(r)
            }
            val descVariants = if (isUnlocked())
                listOf("Opis standard" to true, "Opis krótki" to false)
            else listOf("Opis standard" to true)
            for ((label, premium) in descVariants) {
                val desc = ListingGen.description(inp, premium)
                val labelRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(14), 0, dp(6))
                }
                labelRow.addView(tv(label, 15f, goldLight, bold = true),
                    LinearLayout.LayoutParams(0, -2, 1f))
                labelRow.addView(chip("${desc.length} znaków", textMuted))
                resultCard.addView(labelRow)
                resultCard.addView(tv(desc, 14f, textMain).apply {
                    background = rounded(surface2, 18, stroke)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                })
                val btnRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(10), 0, 0)
                }
                btnRow.addView(smallBtn("Kopiuj opis", "copy") { copyText("Opis", desc) },
                    LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(10) })
                btnRow.addView(smallBtn("Udostępnij", "share") { shareText(desc) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                resultCard.addView(btnRow)
            }
            if (!isUnlocked()) {
                resultCard.addView(tv(
                    "Generator premium (dodatkowe tytuły i opis krótki) jest częścią " +
                        "rozbudowanych danych.",
                    13f, textMuted
                ).apply { setPadding(0, dp(14), 0, dp(8)) })
                resultCard.addView(btn("Obejrzyj reklamę i odblokuj na 24 godziny", iconKind = "spark") { requestUnlock() })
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

    private fun menuRow(iconKind: String, title: String, subtitle: String,
                        accent: Int = gold, onClick: () -> Unit): LinearLayout {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            contentDescription = title
            background = rounded(surface, 22, stroke)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            minimumHeight = dp(64)
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
            setOnClickListener { onClick() }
        }
        val wrap = FrameLayout(this).apply {
            background = rounded(Color.argb(38, Color.red(accent),
                Color.green(accent), Color.blue(accent)), 15)
            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                rightMargin = dp(13)
            }
        }
        wrap.addView(icon(iconKind, accent, 23),
            FrameLayout.LayoutParams(dp(23), dp(23), Gravity.CENTER))
        r.addView(wrap)
        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(tv(title, 15.5f, textMain, bold = true))
        texts.addView(tv(subtitle, 12.5f, textMuted).apply { setPadding(0, dp(2), 0, 0) })
        r.addView(texts, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(tv("›", 22f, textMuted, bold = true))
        pressable(r)
        return r
    }

    private fun moreScreen(): View = screenScroll {
        header(this, "Więcej")
        unlockStatusCard()?.let { addView(it) }
        addView(menuRow("percent", "Ocena oferty",
            "Czy znalezioną ofertę opłaca się kupić i odsprzedać?", green) {
            subScreen = "ocena"; render()
        })
        addView(menuRow("chart", "Statystyki szczegółowe",
            "Wykresy, najlepszy flip i licznik roczny (rozbudowane dane)") {
            subScreen = "statystyki"; render()
        })
        addView(menuRow("chat", "Szablony odpowiedzi",
            "Gotowe odpowiedzi do kupujących, kopiuj i wklej", blue) {
            subScreen = "szablony"; render()
        })

        sectionTitle(this, "Przypomnienia")
        val remCard = card()
        val remRow = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val remTexts = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
        }
        remTexts.addView(tv("Termin nadania paczki", 15.5f, textMain, bold = true))
        remTexts.addView(tv(
            "Powiadomienie dzień przed terminem i w dniu terminu o 9:00. " +
                "Działa lokalnie, bez serwera.",
            12.5f, textMuted
        ).apply { setPadding(0, dp(3), 0, 0) })
        remRow.addView(icon("bell", gold, 24).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(12)
        })
        remRow.addView(remTexts, LinearLayout.LayoutParams(0, -2, 1f))
        val remSwitch = Switch(this@MainActivity).apply {
            isChecked = prefs.getBoolean("reminders_on", false)
            thumbTintList = android.content.res.ColorStateList.valueOf(goldLight)
            trackTintList = android.content.res.ColorStateList.valueOf(surface2)
            contentDescription = "Przypomnienia o terminie nadania paczki"
            setOnCheckedChangeListener { _, checked ->
                prefs.edit().putBoolean("reminders_on", checked).apply()
                if (checked) {
                    ensureNotificationPermission()
                    toast("Przypomnienia włączone")
                } else {
                    toast("Przypomnienia wyłączone")
                }
                rescheduleReminders()
            }
        }
        remRow.addView(remSwitch)
        remCard.addView(remRow)
        addView(remCard)

        sectionTitle(this, "Twoje dane")
        if (isUnlocked()) {
            addView(menuRow("download", "Eksportuj rzeczy do CSV",
                "Arkusz z magazynem i zyskami", green) { exportCsv() })
            addView(menuRow("download", "Kopia zapasowa (eksport JSON)",
                "Plik z wszystkimi rzeczami", blue) { exportBackup() })
            addView(menuRow("box", "Przywróć kopię zapasową (import JSON)",
                "Wczytaj wcześniej zapisany plik", violet) { importBackup() })
        } else {
            addView(unlockCard(
                "Eksport CSV i kopia zapasowa",
                "Rozbudowane dane: eksport magazynu do CSV oraz kopia zapasowa JSON " +
                    "(eksport i import). Twoje rzeczy w aplikacji działają zawsze za darmo."
            ))
        }
        addView(menuRow("trash", "Usuń wszystkie moje dane",
            "Kasuje rzeczy i ustawienia z tego telefonu", red) {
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
            addView(menuRow("trash", "Usuń przykładowe dane",
                "Zostaną tylko Twoje prawdziwe rzeczy", amber) {
                items.removeAll { it.sample }; saveItems(); render()
                toast("Usunięto przykładowe dane")
            })
        }

        sectionTitle(this, "Informacje")
        addView(menuRow("shield", "Prywatność i informacje",
            "Jak działa aplikacja i co dzieje się z danymi", green) {
            subScreen = "prywatnosc"; render()
        })
        if (GoogleRewardedProvider.isPrivacyOptionsRequired(this@MainActivity)) {
            addView(menuRow("shield", "Ustawienia prywatności reklam",
                "Zgoda RODO na reklamy (UMP)", blue) {
                GoogleRewardedProvider.showPrivacyOptions(this@MainActivity)
            })
        }
        val c = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = gradientDrawable(
                intArrayOf(Color.parseColor("#241B04"), surface), 26, goldDeep)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
        c.addView(tv("ZyskFlip 1.1.1", 16f, goldLight, bold = true))
        c.addView(tv(
            "Klasyczne dane zawsze za darmo i bez limitu. Rozbudowane dane odblokowujesz " +
                "jedną reklamą z nagrodą na 24 godziny. Aplikacja pokazuje też dyskretne " +
                "reklamy Start.io (banner, reklamy w liście rzeczy i rzadko pełnoekranową " +
                "po zakończonej akcji).",
            14f, textMuted
        ).apply { setPadding(0, dp(6), 0, 0) })
        addView(c)
        addView(bannerSlot())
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
                "konta i nie wysyła ich na żaden serwer. Przypomnienia o wysyłce działają " +
                "lokalnie na urządzeniu. Rozbudowane dane odblokowujesz " +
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
            c.addView(tv(title, 16f, goldLight, bold = true).apply {
                setPadding(0, dp(12), 0, dp(4))
            })
            c.addView(tv(body, 14f, textMain))
        }
        addView(c)
        addView(btn("Wróć", primary = false) { subScreen = null; render() })
    }

    // ------------------------------------------------------------ Statystyki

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
            statTile("ZYSK ZREALIZOWANY", Fmt.zl(stats.realizedProfit), "wallet",
                green, profitColor(stats.realizedProfit)),
            statTile("PRZEWIDYWANY ZYSK", Fmt.zl(stats.expectedProfit), "chart",
                gold, profitColor(stats.expectedProfit))
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
        addView(row(
            statTile("SPRZEDANE RZECZY", stats.soldCount.toString(), "check", blue),
            statTile("ŚR. CZAS SPRZEDAŻY",
                stats.avgDaysToSell?.let { "${Fmt.pct(it).removeSuffix("%")} dni" } ?: "—",
                "clock", violet)
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
        addView(row(
            statTile("ŚR. ZYSK NA RZECZ",
                if (stats.soldCount > 0) Fmt.zl(stats.realizedProfit / stats.soldCount) else "—",
                "percent", green),
            statTile("ZALEGAJĄCE >30 DNI", stats.staleCount.toString(), "flame",
                if (stats.staleCount > 0) red else textMuted,
                if (stats.staleCount > 0) red else textMain)
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(4) })

        if (stats.profitByMonth.isNotEmpty()) {
            sectionTitle(this, "Zysk wg miesiąca sprzedaży (zł)")
            val c = card()
            val chart = BarChartView(this@MainActivity).apply {
                data = stats.profitByMonth.map { Fmt.monthLabel(it.first) to it.second }
                layoutParams = LinearLayout.LayoutParams(-1, dp(200))
            }
            c.addView(chart)
            addView(c)
        }
        if (stats.profitByCategory.isNotEmpty()) {
            sectionTitle(this, "Zysk wg kategorii")
            val c = card()
            val maxCat = max(1.0, stats.profitByCategory.maxOf { abs(it.second) })
            for ((cat, profit) in stats.profitByCategory) {
                val r = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                r.addView(tv(cat, 14f, textMuted), LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(tv(Fmt.zl(profit), 15f, profitColor(profit), bold = true))
                r.setPadding(0, dp(6), 0, 0)
                c.addView(r)
                c.addView(progressBar((abs(profit) / maxCat).toFloat(),
                    if (profit >= 0) gold else red).apply {
                    (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(6)
                })
            }
            addView(c)
        }
        if (stats.best != null) {
            val c = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = gradientDrawable(
                    intArrayOf(Color.parseColor("#241B04"), surface), 26, goldDeep)
                setPadding(dp(18), dp(16), dp(18), dp(16))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
            }
            val head = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(icon("star", goldLight, 22).apply {
                (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(9)
            })
            head.addView(tv("Najlepszy flip", 15f, goldLight, bold = true))
            c.addView(head)
            c.addView(tv("${stats.best.brand} ${stats.best.name} — ${Fmt.zl(stats.best.profit)}",
                16f, textMain, bold = true).apply { setPadding(0, dp(8), 0, 0) })
            if (stats.worst != null && stats.worst.id != stats.best.id) {
                c.addView(tv("Najsłabszy flip", 15f, textMuted, bold = true)
                    .apply { setPadding(0, dp(14), 0, 0) })
                c.addView(tv("${stats.worst.brand} ${stats.worst.name} — ${Fmt.zl(stats.worst.profit)}",
                    15f, textMain).apply { setPadding(0, dp(4), 0, 0) })
            }
            addView(c)
        }
        val dac = card()
        dac.addView(tv("Sprzedaż w tym roku", 16f, textMain, bold = true))
        dac.addView(tv(
            "${stats.yearSalesCount} transakcji • suma ${Fmt.zl(stats.yearSalesSum)}",
            21f, goldLight, bold = true
        ).apply { setPadding(0, dp(8), 0, dp(8)) })
        dac.addView(progressBar((stats.yearSalesCount / 30f).coerceAtMost(1f), gold))
        dac.addView(tv(
            "Informacyjnie: w ramach przepisów DAC7 platformy takie jak Vinted raportują " +
                "sprzedających, którzy w roku kalendarzowym dokonają co najmniej 30 sprzedaży " +
                "lub przekroczą 2000 EUR przychodu. Sam raport nie oznacza automatycznie podatku — " +
                "to nie jest porada podatkowa. Licznik liczy tylko rzeczy zapisane w tej aplikacji.",
            13f, textMuted
        ).apply { setPadding(0, dp(10), 0, 0) })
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
            val head = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(icon("chat", gold, 21).apply {
                (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(9)
            })
            head.addView(tv(title, 16.5f, textMain, bold = true))
            c.addView(head)
            for ((label, field) in fields) {
                c.addView(tv(label, 12.5f, textMuted, bold = true).apply {
                    setPadding(dp(2), dp(10), 0, dp(5))
                })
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
            c.addView(tv("Tekst (możesz edytować przed kopiowaniem)", 12.5f, textMuted, bold = true)
                .apply { setPadding(dp(2), dp(6), 0, dp(5)) })
            c.addView(preview)
            val btnRow = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
            btnRow.addView(smallBtn("Kopiuj", "copy") { copyText(title, preview.text.toString()) },
                LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(10) })
            btnRow.addView(smallBtn("Udostępnij", "share") { shareText(preview.text.toString()) },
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

            val bundleCard = card()
            bundleCard.addView(tv("Kalkulator rabatu na zestaw", 16.5f, textMain, bold = true)
                .apply { setPadding(0, 0, 0, dp(4)) })
            val pricesF = input("np. 45 + 69 + 30")
            val pctF = input("np. 10", numeric = true)
            val bundleResult = tv("", 16f, goldLight, bold = true)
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
            labeled(bundleCard, "Ceny rzeczy (oddziel znakiem +)", pricesF)
            labeled(bundleCard, "Rabat %", pctF)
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

    // ------------------------------------------------------------ przypomnienia wysyłki

    private fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 201)
        }
    }

    /** Planuje lokalne przypomnienia dla rzeczy "Sprzedane - do wysylki".
     *  Bez serwera i bez uprawnienia do restartu telefonu: plan odswieza
     *  sie przy kazdym otwarciu aplikacji i zmianie danych. */
    private fun rescheduleReminders() {
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(NotificationChannel(
                    ReminderReceiver.CHANNEL_ID, "Termin nadania paczki",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply { description = "Przypomnienia o terminie nadania paczki z Vinted" })
            }
            val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val enabled = prefs.getBoolean("reminders_on", false)
            items.filter { it.status == Status.SOLD_SHIP }.forEach { item ->
                ReminderPlan.reminderTimes(item.soldAt).forEachIndexed { idx, time ->
                    val intent = Intent(this, ReminderReceiver::class.java).apply {
                        putExtra("title", "Nadaj paczkę: " +
                            listOf(item.brand, item.name).filter { it.isNotBlank() }
                                .joinToString(" ").ifBlank { "rzecz" })
                        putExtra("text", "Termin nadania: " +
                            Fmt.dateStr(ShipDeadline.deadline(item.soldAt)) +
                            " (5 dni roboczych od sprzedaży)")
                        putExtra("id", (item.id % 100000).toInt() * 2 + idx)
                    }
                    val pi = PendingIntent.getBroadcast(
                        this, (item.id % 100000).toInt() * 2 + idx, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                    if (enabled) {
                        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, pi)
                    } else {
                        am.cancel(pi)
                    }
                }
            }
        } catch (e: Exception) {
            // przypomnienia sa dodatkiem - blad nie moze wywalic aplikacji
        }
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
