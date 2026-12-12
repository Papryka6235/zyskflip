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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import android.os.Handler
import android.os.Looper
import android.util.LruCache
import android.view.Choreographer
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.FileProvider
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
import android.widget.AutoCompleteTextView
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
    private var onboardingPage = 0
    private var detailItem: Item? = null
    private var formPhotoFile = ""
    private var pendingCameraFile: java.io.File? = null
    private var photoPreview: ImageView? = null
    // v1.4: sortowanie i paginacja listy, cofanie usuniecia, zapis w tle
    private var sortMode: String = ItemSort.DEFAULT
    private var itemsVisible: Int = ListPaging.PAGE_SIZE
    private lateinit var rootLayout: FrameLayout
    private var undoBar: View? = null
    private var pendingDeleted: Item? = null
    private var pendingDeletedIndex: Int = -1
    private val mainHandler = Handler(Looper.getMainLooper())
    private var saveGeneration: Int = 0
    private var pendingSave: Runnable? = null
    private val finalizeDeleteRunnable = Runnable { finalizePendingDelete() }
    // v1.4 O2: cache miniatur/zdjec (maks. 1/8 pamieci aplikacji)
    private val thumbCache = object : LruCache<String, Bitmap>(
        (Runtime.getRuntime().maxMemory() / 8).toInt().coerceAtLeast(4 * 1024 * 1024)
    ) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount
    }

    private val prefs by lazy { getSharedPreferences("zyskflip", Context.MODE_PRIVATE) }

    private fun animationsEnabled(): Boolean = try {
        Settings.Global.getFloat(contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    } catch (e: Exception) { true }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        loadItems()
        sortMode = prefs.getString("sort_mode", ItemSort.DEFAULT) ?: ItemSort.DEFAULT
        if (sortMode !in ItemSort.ALL) sortMode = ItemSort.DEFAULT
        val root = FrameLayout(this).apply { setBackgroundColor(bg) }
        rootLayout = root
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
        // Aktualizacja z v1.1.1: uzytkownik z danymi nie widzi onboardingu.
        if (!prefs.contains("onboarding_done") &&
            (items.isNotEmpty() || prefs.contains("unlock_until"))) {
            prefs.edit().putBoolean("onboarding_done", true).apply()
        }
        showTab(0)
        handleLaunchIntent(intent)
        checkForUpdate()
        // Reklamy (O9): inicjalizacja odroczona po pierwszej klatce, zeby
        // nie opozniac zimnego startu. Zgoda UMP/RODO merytorycznie bez
        // zmian; render po inicjalizacji tylko, gdy zmienil sie stan
        // odblokowania (bez podwojnego rysowania Pulpitu).
        val unlockBeforeInit = unlockUntil
        Choreographer.getInstance().postFrameCallback {
            mainHandler.post {
                if (isFinishing || isDestroyed) return@post
                StartIoRewardedProvider.ensureInit(this) {
                    if (unlockUntil != unlockBeforeInit) render()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    /** Skroty aplikacji / widzet (F8): dodaj rzecz, kalkulator,
     *  ocena oferty, rzeczy do wysylki. */
    private fun handleLaunchIntent(intent: Intent?) {
        when (intent?.getStringExtra("action")) {
            "add_item" -> {
                editingItem = null
                formPhotoFile = ""
                subScreen = "formularz"
                render()
            }
            "calculator" -> showTab(1)
            "offer" -> { tab = 4; subScreen = "ocena"; render() }
            "to_ship" -> {
                tab = 2; subScreen = null
                statusFilter = Status.SOLD_SHIP
                itemsVisible = ListPaging.PAGE_SIZE
                render()
            }
        }
    }

    // ------------------------------------------------------------ aktualizacja aplikacji

    /** Jeden request dziennie do pliku wersji na GitHub Pages; offline-safe. */
    private fun checkForUpdate() {
        val last = prefs.getLong("update_checked_at", 0L)
        if (System.currentTimeMillis() - last < 24L * 60 * 60 * 1000) return
        Thread {
            try {
                val conn = java.net.URL("https://papryka6235.github.io/version.json")
                    .openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.requestMethod = "GET"
                if (conn.responseCode == 200) {
                    val text = conn.inputStream.bufferedReader().use { it.readText() }
                    val info = UpdateCheck.parse(text)
                    val current = try {
                        packageManager.getPackageInfo(packageName, 0).longVersionCode.toInt()
                    } catch (e: Exception) { 4 }
                    prefs.edit().putLong("update_checked_at", System.currentTimeMillis()).apply()
                    if (info != null && UpdateCheck.isNewer(info, current)) {
                        prefs.edit()
                            .putInt("update_version_code", info.versionCode)
                            .putString("update_version_name", info.versionName)
                            .putString("update_url", info.url)
                            .putString("update_notes", info.notes)
                            .apply()
                        runOnUiThread { if (!isFinishing && !isDestroyed) render() }
                    }
                }
                conn.disconnect()
            } catch (e: Exception) {
                // brak sieci / brak pliku wersji: cisza, aplikacja dziala dalej
            }
        }.start()
    }

    /** Baner "dostepna aktualizacja" (Pulpit i Wiecej), zamykalny per wersja. */
    private fun updateBanner(): LinearLayout? {
        val code = prefs.getInt("update_version_code", 0)
        if (code <= 0 || code == prefs.getInt("update_dismissed_code", 0)) return null
        val name = prefs.getString("update_version_name", "") ?: ""
        val url = prefs.getString("update_url", "") ?: ""
        val notes = prefs.getString("update_notes", "") ?: ""
        if (url.isBlank()) return null
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = gradientDrawable(
                intArrayOf(Color.parseColor("#123524"), surface), 24, greenDark)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
        c.addView(tv("Dostępna aktualizacja ZyskFlip $name", 15.5f, green, bold = true))
        if (notes.isNotBlank()) c.addView(tv(notes, 13f, textMuted)
            .apply { setPadding(0, dp(4), 0, dp(10)) })
        val rowBtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        rowBtns.addView(smallBtn("Pobierz aktualizację", "download") {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (e: Exception) { toast("Nie udało się otworzyć linku") }
        }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(10) })
        rowBtns.addView(smallBtn("Później", null) {
            prefs.edit().putInt("update_dismissed_code", code).apply()
            render()
        }, LinearLayout.LayoutParams(0, -2, 1f))
        c.addView(rowBtns)
        return c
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
            !prefs.getBoolean("onboarding_done", false) -> onboardingScreen()
            subScreen == "formularz" -> itemFormScreen()
            subScreen == "szczegoly" -> itemDetailScreen()
            subScreen == "statystyki" -> statsScreen()
            subScreen == "szablony" -> templatesScreen()
            subScreen == "prywatnosc" -> privacyScreen()
            subScreen == "ocena" -> offerScreen()
            subScreen == "plan_zalegajacych" -> stalePlanScreen()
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
        // O5: animujemy maks. pierwsze 8 kart; reszta pojawia sie od razu.
        for (i in 0 until UiPerf.staggerCount(col.childCount)) {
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
        // Szerokosc slotu jako float: dzielenie calkowite gubilo reszte pikseli
        // i srodek wskaznika rozjezdzal sie ze srodkiem kolumny ikony.
        val slot = (pillWidth - dp(16)).toFloat() / navLabels.size
        val lp = navIndicator.layoutParams as FrameLayout.LayoutParams
        lp.width = Math.round(slot)
        navIndicator.layoutParams = lp
        // Wskaznik ma juz leftMargin dp(8) (jak padding wiersza kolumn), wiec
        // translationX liczymy od zera. Wczesniej dodawano tu jeszcze dp(8),
        // przez co zlote wypelnienie uciekalo o 8 dp w prawo od ikony i etykiety
        // przy kazdej zakladce.
        val targetX = slot * tab
        if (animate && animationsEnabled()) {
            navIndicator.animate().translationX(targetX).setDuration(280)
                .setInterpolator(DecelerateInterpolator()).start()
        } else {
            navIndicator.animate().cancel()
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
                "camera" -> { rrect(3.5f, 7f, 20.5f, 19f, 2.5f); path(8.5f, 7f, 10f, 4.5f, 14f, 4.5f, 15.5f, 7f); circle(12f, 13f, 3.4f) }
                "image" -> { rrect(3.5f, 5f, 20.5f, 19f, 2.5f); circle(8.5f, 10f, 1.8f, true); path(4f, 18f, 10f, 12.5f, 14f, 16f, 17f, 13.5f, 20f, 18f) }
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

    /** Pole z autouzupelnianiem z wlasnej historii (F4: marka/zrodlo/miejsce). */
    private fun autoInput(hint: String, initial: String = "",
                          suggestions: List<String>): AutoCompleteTextView =
        AutoCompleteTextView(this).apply {
            this.hint = hint
            setText(initial)
            setHintTextColor(Color.parseColor("#6E6A82"))
            setTextColor(textMain)
            textSize = 16f
            background = rounded(surface2, 18, stroke)
            setPadding(dp(15), dp(13), dp(15), dp(13))
            minHeight = dp(52)
            inputType = InputType.TYPE_CLASS_TEXT
            threshold = 1
            setDropDownBackgroundDrawable(rounded(surface2, 18, stroke))
            val adapter = object : ArrayAdapter<String>(
                this@MainActivity, android.R.layout.simple_dropdown_item_1line, suggestions
            ) {
                override fun getView(pos: Int, convertView: View?, parent: ViewGroup): View {
                    val v = super.getView(pos, convertView, parent) as TextView
                    v.setTextColor(textMain); v.textSize = 15.5f
                    v.setPadding(dp(15), dp(12), dp(15), dp(12))
                    return v
                }
            }
            setAdapter(adapter)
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
                prefs.edit().putString("unlock_source", "reklama").apply()
                toast("Rozbudowane dane odblokowane na 24 godziny")
                render()
            },
            onUnavailable = {
                // Plan B: reklama rewarded niedostepna (Start.io i AdMob nie
                // zwrocily reklamy) - awaryjne darmowe odblokowanie na 24 h.
                // Nie jest to nagroda za klikniecie reklamy.
                AlertDialog.Builder(this)
                    .setTitle("Reklama chwilowo niedostępna")
                    .setMessage(EmergencyUnlock.MESSAGE)
                    .setPositiveButton("Odblokuj awaryjnie na 24 h za darmo") { _, _ ->
                        unlockUntil = EmergencyUnlock.grant(unlockUntil)
                        prefs.edit().putString("unlock_source", "awaryjne").apply()
                        toast("Rozbudowane dane odblokowane awaryjnie na 24 godziny")
                        render()
                    }
                    .setNegativeButton("Nie teraz", null)
                    .show()
            })
    }

    /** Dobrowolne wsparcie tworcy (v1.3, zakladka Wiecej): reklama rewarded,
     *  po obejrzeniu do konca realna nagroda - rozbudowane dane na 24 h.
     *  Reklama niedostepna = tylko komunikat, bez awaryjnego odblokowania. */
    private fun requestSupport() {
        toast("Ładowanie reklamy…")
        AdsConfig.provider.show(this,
            onReward = {
                unlockUntil = SupportAd.grant(unlockUntil)
                prefs.edit().putString("unlock_source", "wsparcie").apply()
                toast(SupportAd.THANKS)
                render()
            },
            onUnavailable = {
                AlertDialog.Builder(this)
                    .setTitle("Reklama chwilowo niedostępna")
                    .setMessage(SupportAd.UNAVAILABLE)
                    .setPositiveButton("Rozumiem", null)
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

    /**
     * Zapis magazynu (O6): kodowanie JSON i zapis w tle z debounce,
     * na migawce danych (kopia rzeczy), zeby nie blokowac UI przy
     * duzym magazynie. Przy okazji zapisuje gotowe podsumowanie
     * widzetu, zeby widzet nie dekodowal calego JSON. Flush w onPause.
     */
    private fun saveItems(immediate: Boolean = false) {
        val snapshot = items.map {
            it.copy(priceHistory = it.priceHistory.toMutableList(), photoData = "")
        }
        val summary = ShipWidget.summary(snapshot)
        val generation = ++saveGeneration
        pendingSave?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            Thread {
                try {
                    prefs.edit()
                        .putString("items", BackupJson.encode(snapshot))
                        .putString("widget_label", ShipWidget.label(summary))
                        .putString("widget_names", summary.firstNames.joinToString(", "))
                        .apply()
                    if (generation == saveGeneration) {
                        rescheduleReminders(snapshot)
                        ShipWidgetProvider.refreshAll(this)
                    }
                } catch (e: Exception) {
                    // zapis w tle nie moze wywalic aplikacji
                }
            }.start()
        }
        pendingSave = task
        if (immediate) task.run()
        else mainHandler.postDelayed(task, UiPerf.SAVE_DEBOUNCE_MS)
    }

    override fun onPause() {
        // Flush zapisu z debounce, zeby dane nie zginely przy zamknieciu.
        pendingSave?.let { mainHandler.removeCallbacks(it); it.run() }
        super.onPause()
    }

    override fun onDestroy() {
        finalizePendingDelete()
        super.onDestroy()
    }

    // ------------------------------------------------------------ cofanie usuniecia (F9)

    private fun deleteItemWithUndo(item: Item) {
        finalizePendingDelete()
        val index = items.indexOf(item)
        if (index < 0) return
        items.removeAt(index)
        pendingDeleted = item
        pendingDeletedIndex = index
        saveItems()
        render()
        showUndoBar(item)
        mainHandler.postDelayed(finalizeDeleteRunnable, 6000)
    }

    private fun undoDelete() {
        val item = pendingDeleted ?: return
        mainHandler.removeCallbacks(finalizeDeleteRunnable)
        pendingDeleted = null
        items.add(pendingDeletedIndex.coerceIn(0, items.size), item)
        hideUndoBar()
        saveItems()
        render()
        toast("Przywrócono rzecz")
    }

    /** Po uplywie czasu na cofniecie: kasujemy zdjecie i miniature. */
    private fun finalizePendingDelete() {
        val item = pendingDeleted ?: return
        pendingDeleted = null
        mainHandler.removeCallbacks(finalizeDeleteRunnable)
        hideUndoBar()
        deletePhotoFiles(item.photoFile)
    }

    private fun showUndoBar(item: Item) {
        hideUndoBar()
        if (!::rootLayout.isInitialized) return
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(surface2, 20, goldDeep)
            setPadding(dp(16), dp(10), dp(10), dp(10))
            elevation = dp(10).toFloat()
        }
        bar.addView(tv("Usunięto „${item.name.ifBlank { "rzecz" }}”", 14.5f, textMain),
            LinearLayout.LayoutParams(0, -2, 1f))
        bar.addView(smallBtn("Cofnij", "check") { undoDelete() })
        rootLayout.addView(bar, FrameLayout.LayoutParams(-1, -2).apply {
            gravity = Gravity.BOTTOM
            leftMargin = dp(16); rightMargin = dp(16); bottomMargin = dp(100)
        })
        undoBar = bar
    }

    private fun hideUndoBar() {
        undoBar?.let { if (::rootLayout.isInitialized) rootLayout.removeView(it) }
        undoBar = null
    }

    /** Kasuje zdjecie rzeczy wraz z miniatura i wpisami cache. */
    private fun deletePhotoFiles(fileName: String) {
        if (fileName.isBlank()) return
        try { java.io.File(photosDir(), fileName).delete() } catch (e: Exception) { }
        try {
            java.io.File(photosDir(), ThumbSpec.thumbFileName(fileName)).delete()
        } catch (e: Exception) { }
        thumbCache.remove("$fileName@${ThumbSpec.THUMB_MAX_PX}")
        thumbCache.remove("$fileName@${ThumbSpec.PHOTO_MAX_PX}")
    }

    /** Karta mini-statusu DAC7 (F1, darmowa): liczby roku i progi. */
    private fun miniDacCard(): LinearLayout {
        val basic = BasicStatsCalc.compute(items)
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, 24, stroke)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        head.addView(icon("shield", gold, 21).apply {
            (layoutParams as LinearLayout.LayoutParams).rightMargin = dp(9)
        })
        head.addView(tv("Sprzedaż w tym roku (DAC7)", 15.5f, textMain, bold = true),
            LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(chip("za darmo", green))
        c.addView(head)
        c.addView(tv(BasicStatsCalc.miniDac7Label(basic), 13.5f, textMuted)
            .apply { setPadding(0, dp(8), 0, 0) })
        return c
    }

    // ------------------------------------------------------------ onboarding (v1.2)

    private fun onboardingScreen(): View = screenScroll {
        val pages = listOf(
            Triple("Policz prawdziwy zysk",
                "Na Vinted sprzedający nie płaci prowizji — dostajesz 100% swojej ceny. " +
                    "Kalkulator policzy zysk na czysto, marżę i cenę minimalną, " +
                    "a ocena oferty podpowie, czy warto kupić rzecz do odsprzedaży.",
                "calc"),
            Triple("Pilnuj magazynu i wysyłek",
                "Dodawaj rzeczy ze zdjęciem, źródłem zakupu i miejscem przechowywania. " +
                    "ZyskFlip przypomni o terminie nadania paczki i podpowie obniżkę, " +
                    "gdy ogłoszenie zalega.",
                "box"),
            Triple("Twoje dane, Twoje konto",
                "Bez logowania na Vinted i bez automatyzacji — konto jest bezpieczne, " +
                    "a dane zostają na telefonie. Klasyczne funkcje są zawsze za darmo; " +
                    "rozbudowane odblokowujesz jedną reklamą z nagrodą na 24 godziny.",
                "shield")
        )
        val (title, body, iconKind) = pages[onboardingPage.coerceIn(0, pages.lastIndex)]
        header(this, "Witaj w ZyskFlip")
        val c = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = gradientDrawable(
                intArrayOf(Color.parseColor("#241B04"), surface), 28, goldDeep)
            setPadding(dp(24), dp(26), dp(24), dp(22))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(16) }
        }
        c.addView(icon(iconKind, goldLight, 54).apply {
            layoutParams = LinearLayout.LayoutParams(dp(54), dp(54))
        })
        c.addView(tv(title, 22f, textMain, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(16), 0, dp(10))
        })
        c.addView(tv(body, 15f, textMuted).apply { gravity = Gravity.CENTER })
        c.addView(tv("${onboardingPage + 1} / ${pages.size}", 13f, gold, bold = true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(18), 0, 0)
        })
        addView(c)
        if (onboardingPage < pages.lastIndex) {
            addView(btn("Dalej", iconKind = "spark") { onboardingPage++; render() })
            addView(btn("Pomiń", primary = false) {
                prefs.edit().putBoolean("onboarding_done", true).apply()
                render()
            })
        } else {
            addView(btn("Dodaj pierwszą rzecz", iconKind = "plus") {
                prefs.edit().putBoolean("onboarding_done", true).apply()
                editingItem = null; formPhotoFile = ""; subScreen = "formularz"; render()
            })
            addView(btn("Zacznij od Pulpitu", primary = false) {
                prefs.edit().putBoolean("onboarding_done", true).apply()
                showTab(0)
            })
        }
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
        updateBanner()?.let { addView(it) }
        unlockStatusCard()?.let { addView(it) }
        if (BackupReminder.isDue(items.count { !it.sample },
                prefs.getLong("last_backup_at", 0L),
                prefs.getLong("backup_snooze_until", 0L))) {
            val bc = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(surface, 24, stroke)
                setPadding(dp(16), dp(14), dp(16), dp(14))
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
            }
            bc.addView(tv("Zrób kopię zapasową", 15.5f, textMain, bold = true))
            bc.addView(tv(
                "Dane są tylko na tym telefonie. Darmowa kopia JSON chroni magazyn " +
                    "przed utratą telefonu.",
                13f, textMuted).apply { setPadding(0, dp(4), 0, dp(10)) })
            val brow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            brow.addView(smallBtn("Eksportuj kopię (za darmo)", "download") { exportBackup() },
                LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(10) })
            brow.addView(smallBtn("Za 7 dni", null) {
                prefs.edit().putLong("backup_snooze_until",
                    System.currentTimeMillis() + BackupReminder.SNOOZE_MS).apply()
                render()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            bc.addView(brow)
            addView(bc)
        }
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
            c.addView(btn("Dodaj pierwszą rzecz", iconKind = "plus") {
                editingItem = null; formPhotoFile = ""; subScreen = "formularz"; render()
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
            ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
            // F10: statystyki podstawowe za darmo (2 liczby, bez wykresow premium)
            val basic = BasicStatsCalc.compute(items)
            addView(row(
                statTile("SPRZEDANE W MIESIĄCU", basic.soldThisMonth.toString(),
                    "check", blue),
                statTile("ZYSK W TYM TYGODNIU", Fmt.zl(basic.profitThisWeek),
                    "chart", green, profitColor(basic.profitThisWeek))
            ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(14) })
            // F1: mini-status DAC7 za darmo
            addView(miniDacCard())
            // Cele miesiaca: tylko gdy rozbudowane aktywne i cel ustawiony
            val goalProfit = Fmt.parse(prefs.getString("goal_profit", "") ?: "")
            if (isUnlocked() && goalProfit > 0) {
                val prog = Goals.progress(monthProfit, goalProfit)
                val gc = card()
                gc.addView(tv("Cel zysku w tym miesiącu", 15.5f, textMain, bold = true))
                gc.addView(tv(
                    "${Fmt.zl(monthProfit)} z ${Fmt.zl(goalProfit)}" +
                        if (prog.reached) " — cel osiągnięty!" 
                        else " — brakuje ${Fmt.zl(prog.remaining)}",
                    14f, goldLight, bold = true).apply { setPadding(0, dp(6), 0, 0) })
                gc.addView(progressBar(prog.fraction, if (prog.reached) green else gold))
                addView(gc)
            }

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
                // Plan akcji (rozbudowane); podstawowe ostrzezenie wyzej darmowe
                addView(smallBtn(
                    if (isUnlocked()) "Plan akcji dla zalegających"
                    else "Plan akcji dla zalegających (rozbudowane)", "flame") {
                    if (isUnlocked()) { subScreen = "plan_zalegajacych"; render() }
                    else AlertDialog.Builder(this@MainActivity)
                        .setTitle("Plan akcji — rozbudowane dane")
                        .setMessage(
                            "Zbiorczy plan dla zalegających ogłoszeń: obniż do konkretnej " +
                                "ceny, odśwież, połącz w zestaw, rozważ Podbicie.\n\n" +
                                "Jedna reklama z nagrodą odblokowuje wszystkie " +
                                "rozbudowane dane na 24 godziny. Lista zalegających " +
                                "powyżej działa zawsze za darmo.")
                        .setPositiveButton("Obejrzyj reklamę i odblokuj na 24 godziny") { _, _ ->
                            requestUnlock()
                        }
                        .setNegativeButton("Nie teraz", null)
                        .show()
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(-1, -2)
                        .apply { bottomMargin = dp(14) }
                })
            }
        }
        sectionTitle(this, "Szybkie akcje")
        addView(row(
            smallBtn("Policz zysk", "calc") { showTab(1) },
            smallBtn("Oceń ofertę", "percent") { subScreen = "ocena"; render() }
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
        // Pusty magazyn: przycisk dodawania jest tylko w karcie pustego
        // stanu wyzej, wiec w szybkich akcjach zostaje samo Ogłoszenie.
        if (AddButtonVisibility.showRegularAdd(items.size)) {
            addView(row(
                smallBtn("Dodaj rzecz", "plus") {
                    editingItem = null; subScreen = "formularz"; render()
                },
                smallBtn("Ogłoszenie", "pen") { showTab(3) }
            ))
        } else {
            addView(row(
                smallBtn("Ogłoszenie", "pen") { showTab(3) }
            ))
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
        // Ocena v2 (rozbudowane): rezerwa negocjacji i koszt Podbicia
        val reserveF = input("np. 10",
            prefs.getString("offer_reserve_pct", "10") ?: "10", numeric = true)
        val promoF = input("np. 4,99",
            prefs.getString("offer_promo", "") ?: "", numeric = true)
        val resultCard = card(28)
        val v2Card = card(28)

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

            // Ocena oferty v2 (rozbudowane): tabela marz, rezerwa, werdykt
            if (isUnlocked()) {
                prefs.edit()
                    .putString("offer_reserve_pct", reserveF.text.toString())
                    .putString("offer_promo", promoF.text.toString())
                    .apply()
                val v2 = OfferEvalV2.evaluate(
                    offerPrice = Fmt.parse(offerF.text.toString()),
                    resalePrice = r.suggestedMid,
                    costs = Fmt.parse(costsF.text.toString()),
                    targetProfit = Fmt.parse(targetF.text.toString()),
                    negotiationReservePct = Fmt.parse(reserveF.text.toString()),
                    promotionCost = Fmt.parse(promoF.text.toString())
                )
                v2Card.removeAllViews()
                v2Card.background = gradientDrawable(
                    intArrayOf(Color.parseColor("#241B04"), surface), 28, goldDeep)
                v2Card.addView(tv("Ocena oferty v2", 17f, textMain, bold = true))
                v2Card.addView(tv(v2.verdict, 16f,
                    when {
                        v2.verdict.startsWith("Kup teraz") -> green
                        v2.verdict.startsWith("Negocjuj") -> goldLight
                        v2.verdict.startsWith("Odpuść") -> red
                        else -> textMuted
                    }, bold = true).apply { setPadding(0, dp(8), 0, dp(6)) })
                fun v2line(label: String, value: String, bold: Boolean = false) {
                    val rowL = LinearLayout(this@MainActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        setPadding(0, dp(4), 0, dp(4))
                    }
                    rowL.addView(tv(label, 14f, textMuted),
                        LinearLayout.LayoutParams(0, -2, 1f))
                    rowL.addView(tv(value, 15f, if (bold) goldLight else textMain, bold))
                    v2Card.addView(rowL)
                }
                v2Card.addView(tv("Maks. cena zakupu dla marży (zysk / cena odsprzedaży):",
                    13f, textMuted, bold = true).apply { setPadding(0, dp(6), 0, dp(2)) })
                for ((margin, maxBuy) in v2.marginTable) {
                    v2line("Marża ${margin.toInt()}%", Fmt.zl(maxBuy))
                }
                v2line("Rezerwa na negocjacje", Fmt.zl(v2.negotiationReserve))
                v2line("Maks. zakup z rezerwą i Podbiciem",
                    Fmt.zl(v2.maxBuyWithReserve), bold = true)
                v2Card.addView(tv(
                    "Szacunek, nie gwarancja zysku. Cena odsprzedaży to środek " +
                        "widełek wg stanu rzeczy.",
                    12f, textMuted).apply { setPadding(0, dp(10), 0, 0) })
            }
        }
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        listOf(offerF, shopF, costsF, targetF, reserveF, promoF)
            .forEach { it.addTextChangedListener(watcher) }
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
        sectionTitle(this, "Rozbudowane dane")
        if (isUnlocked()) {
            unlockStatusCard()?.let { addView(it) }
            addView(row(
                labeledField("Rezerwa na negocjacje %", reserveF),
                labeledField("Podbicie (zł, opcjonalnie)", promoF)
            ))
            addView(v2Card)
            addView(btn("Zapisz do magazynu jednym tapnięciem", iconKind = "plus") {
                val offer = Fmt.parse(offerF.text.toString())
                if (offer <= 0) { toast("Wpisz cenę oferty"); return@btn }
                val r = OfferEval.evaluate(
                    offer, Fmt.parse(shopF.text.toString()),
                    condSp.selectedItem.toString(), Fmt.parse(costsF.text.toString()),
                    Fmt.parse(targetF.text.toString()))
                val item = Item(
                    name = nameF.text.toString().trim()
                        .ifBlank { "Rzecz z oceny oferty" },
                    buyPrice = offer,
                    costs = Fmt.parse(costsF.text.toString()),
                    listPrice = r.suggestedMid,
                    condition = condSp.selectedItem.toString(),
                    status = Status.PREPARE,
                    notes = "Ocena oferty v2: ${r.verdict}, cena sklepowa " +
                        Fmt.zl(Fmt.parse(shopF.text.toString()))
                )
                if (item.listPrice > 0) PriceHistory.record(item, item.listPrice)
                items.add(item)
                saveItems()
                toast("Zapisano do magazynu")
                tab = 2; subScreen = null; render()
            })
        } else {
            addView(unlockCard(
                "Ocena oferty v2",
                "Tabela maks. ceny zakupu dla marży 25/35/45/55%, rezerwa na " +
                    "negocjacje i Podbicie, werdykt „kup teraz / negocjuj do X / " +
                    "odpuść” oraz zapis do magazynu jednym tapnięciem.\n\n" +
                    "Podstawowa ocena oferty powyżej działa zawsze za darmo."
            ))
        }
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

    /** Dekodowanie dwuprzebiegowe z inSampleSize (O8): najpierw wymiary,
     *  potem obraz w rozdzielczosci bliskiej docelowej - bez OOM na
     *  zdjeciach 50 MP. */
    private fun decodeSampledFile(file: java.io.File, maxPx: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = ThumbSpec.sampleSize(bounds.outWidth, bounds.outHeight, maxPx)
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    } catch (e: Exception) { null }

    private fun decodeSampledStream(
        open: () -> java.io.InputStream?, maxPx: Int
    ): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = ThumbSpec.sampleSize(bounds.outWidth, bounds.outHeight, maxPx)
        }
        open()?.use { BitmapFactory.decodeStream(it, null, opts) }
    } catch (e: Exception) { null }

    /**
     * Laduje zdjecie/miniature w tle z LruCache (O2). Dla miniatury
     * (320 px) tworzy plik thumb_ obok zdjecia, jesli jeszcze nie istnieje
     * (np. zdjecia sprzed v1.4 albo z kopii zapasowej).
     */
    private fun loadPhotoAsync(iv: ImageView, fileName: String, maxPx: Int) {
        if (fileName.isBlank()) { iv.visibility = View.GONE; return }
        val key = "$fileName@$maxPx"
        iv.tag = key
        thumbCache.get(key)?.let {
            iv.setImageBitmap(it); iv.visibility = View.VISIBLE; return
        }
        Thread {
            val bmp = try {
                val full = java.io.File(photosDir(), fileName)
                if (!full.exists()) null
                else if (maxPx <= ThumbSpec.THUMB_MAX_PX) {
                    val thumb = java.io.File(photosDir(), ThumbSpec.thumbFileName(fileName))
                    if (!thumb.exists()) {
                        decodeSampledFile(full, ThumbSpec.THUMB_MAX_PX)?.let { decoded ->
                            val scale = minOf(1f, ThumbSpec.THUMB_MAX_PX.toFloat() /
                                maxOf(decoded.width, decoded.height))
                            val scaled = if (scale < 1f) Bitmap.createScaledBitmap(
                                decoded,
                                (decoded.width * scale).toInt().coerceAtLeast(1),
                                (decoded.height * scale).toInt().coerceAtLeast(1), true)
                            else decoded
                            java.io.FileOutputStream(thumb).use { out ->
                                scaled.compress(Bitmap.CompressFormat.JPEG, 70, out)
                            }
                        }
                    }
                    if (thumb.exists()) decodeSampledFile(thumb, ThumbSpec.THUMB_MAX_PX)
                    else decodeSampledFile(full, ThumbSpec.THUMB_MAX_PX)
                } else decodeSampledFile(full, maxPx)
            } catch (e: Exception) { null }
            if (bmp != null) {
                thumbCache.put(key, bmp)
                mainHandler.post {
                    if (iv.tag == key) {
                        iv.setImageBitmap(bmp); iv.visibility = View.VISIBLE
                    }
                }
            }
        }.start()
    }

    private fun itemCard(item: Item): LinearLayout {
        val c = card(24)
        if (item.photoFile.isNotBlank()) {
            val iv = ImageView(this).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "Zdjęcie: ${item.name}"
                background = rounded(surface2, 18, stroke)
                layoutParams = LinearLayout.LayoutParams(-1, dp(150)).apply {
                    bottomMargin = dp(12)
                }
            }
            c.addView(iv)
            loadPhotoAsync(iv, item.photoFile, ThumbSpec.THUMB_MAX_PX)
        }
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
        val meta = listOf(
            item.source.takeIf { it.isNotBlank() }?.let { "Źródło: $it" },
            item.storage.takeIf { it.isNotBlank() }?.let { "Miejsce: $it" }
        ).filterNotNull().joinToString(" • ")
        if (meta.isNotEmpty()) c.addView(tv(meta, 12.5f, textMuted)
            .apply { setPadding(0, dp(4), 0, 0) })
        // F2: prosty podglad historii ceny za darmo
        PriceHistoryPreview.label(item)?.let { history ->
            val lastChange = PriceHistoryPreview.lastChangeLabel(item)
            c.addView(tv(
                "Historia ceny: $history" +
                    if (lastChange != null) " • $lastChange" else "",
                12.5f, textMuted
            ).apply { setPadding(0, dp(4), 0, 0) })
        }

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
            item.isStale30() || item.isStale14() -> {
                val staleColor = if (item.isStale30()) red else amber
                val advice = StaleAction.advice(item)
                c.addView(tv(
                    "Wystawione ${item.daysListed()} dni — podpowiedź: obniż do " +
                        "${Fmt.zl(advice.suggestedPrice)}" +
                        if (advice.discountPct > 0.5)
                            " (-${Fmt.pct(advice.discountPct)}, zysk ${Fmt.zl(advice.profitAtSuggested)})"
                        else " (cena minimalna)",
                    14f, staleColor, bold = true).apply { setPadding(0, dp(9), 0, 0) })
                c.addView(progressBar(
                    if (item.isStale30()) 1f else item.daysListed() / 30f, staleColor))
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
        val options = mutableListOf("Szczegóły i historia ceny", "Edytuj",
            "Duplikuj rzecz", "Zmień status")
        if (item.status == Status.LISTED) {
            options += "Kalkulator obniżki (-10/-20/-30%)"
            options += "Checklista odświeżenia ogłoszenia"
        }
        options += "Usuń"
        AlertDialog.Builder(this)
            .setTitle(listOf(item.brand, item.name).filter { it.isNotBlank() }
                .joinToString(" ").ifBlank { "Rzecz" })
            .setItems(options.toTypedArray()) { _, which ->
                when (options[which]) {
                    "Szczegóły i historia ceny" -> {
                        detailItem = item; subScreen = "szczegoly"; render()
                    }
                    "Checklista odświeżenia ogłoszenia" -> AlertDialog.Builder(this)
                        .setTitle("Odśwież ogłoszenie")
                        .setMessage(StaleAction.refreshChecklist
                            .joinToString("\n") { "• $it" } +
                            "\n\nZmiany wprowadź ręcznie w ogłoszeniu na Vinted.")
                        .setPositiveButton("OK", null)
                        .show()
                    "Edytuj" -> {
                        editingItem = item; formPhotoFile = item.photoFile
                        subScreen = "formularz"; render()
                    }
                    "Duplikuj rzecz" -> {
                        // Kopia trafia do magazynu dopiero po zapisaniu
                        // formularza (Anuluj = brak kopii).
                        val copy = ItemDuplicator.duplicate(
                            item, System.currentTimeMillis())
                        editingItem = copy
                        formPhotoFile = ""
                        subScreen = "formularz"
                        render()
                        toast("Zduplikowano — uzupełnij nazwę i zdjęcie kopii")
                    }
                    "Zmień status" -> changeStatus(item)
                    "Kalkulator obniżki (-10/-20/-30%)" -> discountDialog(item)
                    "Usuń" -> AlertDialog.Builder(this)
                        .setTitle("Usunąć rzecz?")
                        .setMessage("„${item.name}” zniknie z magazynu. " +
                            "Przez kilka sekund będziesz mógł cofnąć usunięcie.")
                        .setPositiveButton("Usuń") { _, _ -> deleteItemWithUndo(item) }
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
        val advice = StaleAction.advice(item)
        sb.append("\nPodpowiedź dla zalegającego ogłoszenia: ${Fmt.zl(advice.suggestedPrice)}" +
            " (cena minimalna ${Fmt.zl(advice.minPrice)}, zysk ${Fmt.zl(advice.profitAtSuggested)}).\n")
        if (item.priceHistory.isNotEmpty())
            sb.append("Historia ceny: ${PriceHistory.label(item)}\n")
        sb.append("\nObniżka w aplikacji zmienia tylko Twoje notatki — " +
            "cenę na Vinted zmień ręcznie w ogłoszeniu.")
        val labels = arrayOf("Zastosuj podpowiedź", "Zastosuj -10%", "Zastosuj -20%",
            "Zastosuj -30%", "Zamknij")
        AlertDialog.Builder(this)
            .setTitle("Kalkulator obniżki")
            .setMessage(sb.toString())
            .setItems(labels) { _, which ->
                if (which < 4) {
                    PriceHistory.record(item, item.listPrice)
                    item.listPrice = if (which == 0) advice.suggestedPrice
                    else Calc.afterDiscount(item.listPrice, item.totalCosts,
                        listOf(10.0, 20.0, 30.0)[which - 1]).first
                    PriceHistory.record(item, item.listPrice)
                    saveItems(); render()
                    toast("Nowa cena w magazynie: ${Fmt.zl(item.listPrice)}")
                }
            }
            .show()
    }

    private fun itemsScreen(): View = screenScroll {
        header(this, "Rzeczy", "Twój magazyn sprzedaży na Vinted (${items.size})")

        // Kontener listy odswiezany osobno (O4): pisanie w wyszukiwarce
        // nie przebudowuje ekranu, wiec fokus i klawiatura zostaja.
        val listContainer = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
        }
        val chipsHolder = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
        }

        fun refreshList() {
            listContainer.removeAllViews()
            val filtered = ItemSort.sort(items.filter { item ->
                (statusFilter == null || item.status == statusFilter) &&
                    (searchQuery.isBlank() ||
                        item.name.contains(searchQuery, ignoreCase = true) ||
                        item.brand.contains(searchQuery, ignoreCase = true) ||
                        item.source.contains(searchQuery, ignoreCase = true) ||
                        item.storage.contains(searchQuery, ignoreCase = true))
            }, sortMode)

            if (filtered.isEmpty()) {
                val c = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = rounded(surface, 26, stroke)
                    setPadding(dp(22), dp(18), dp(22), dp(20))
                    layoutParams = LinearLayout.LayoutParams(-1, -2)
                        .apply { bottomMargin = dp(14) }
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
                    if (items.isEmpty())
                        "Dodaj pierwszą rzecz i pilnuj jej zysku oraz terminu wysyłki."
                    else "Zmień filtr albo wyszukiwanie.",
                    13.5f, textMuted
                ).apply { gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(14)) })
                if (AddButtonVisibility.showEmptyStateAdd(items.size)) {
                    c.addView(btn("Dodaj pierwszą rzecz", iconKind = "plus") {
                        editingItem = null; formPhotoFile = ""
                        subScreen = "formularz"; render()
                    })
                }
                listContainer.addView(c)
                return
            }

            // O3: paginacja po 50 kart - wejscie i filtrowanie nie zaleza
            // od rozmiaru magazynu.
            val visible = ListPaging.page(filtered, itemsVisible)
            listContainer.addView(tv(
                "Pokazano ${visible.size} z ${filtered.size} rzeczy",
                12.5f, textMuted, bold = true
            ).apply { setPadding(dp(2), 0, 0, dp(10)) })
            visible.forEach { item -> listContainer.addView(itemCard(item)) }
            if (ListPaging.hasMore(filtered.size, itemsVisible)) {
                listContainer.addView(btn(
                    "Pokaż więcej (${filtered.size - visible.size} kolejnych)",
                    primary = false, iconKind = "plus") {
                    itemsVisible = ListPaging.nextVisible(itemsVisible)
                    refreshList()
                })
            }
        }

        fun buildChips() {
            chipsHolder.removeAllViews()
            val chips = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val chipScroll = android.widget.HorizontalScrollView(this@MainActivity).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = LinearLayout.LayoutParams(-1, -2)
                    .apply { bottomMargin = dp(14) }
            }
            fun filterChip(label: String, value: String?) {
                val active = statusFilter == value
                val b = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER
                    isClickable = true
                    contentDescription = label
                    background = if (active) goldGradient(18)
                        else rounded(surface2, 18, stroke)
                    setPadding(dp(15), dp(10), dp(15), dp(10))
                    minimumHeight = dp(44)
                    layoutParams = LinearLayout.LayoutParams(-2, -2)
                        .apply { rightMargin = dp(8) }
                    setOnClickListener {
                        statusFilter = value
                        itemsVisible = ListPaging.PAGE_SIZE
                        buildChips()
                        refreshList()
                    }
                }
                b.addView(tv(label, 13.5f, if (active) inkOnGold else textMain,
                    bold = true))
                pressable(b)
                chips.addView(b)
            }
            filterChip("Wszystkie", null)
            for (st in Status.ALL) filterChip(st, st)
            chipScroll.addView(chips)
            chipsHolder.addView(chipScroll)
        }

        // O4: debounce 250 ms + odswiezanie tylko listy (bez utraty fokusu)
        val searchF = input("Szukaj po nazwie lub marce…", searchQuery)
        var searchTask: Runnable? = null
        searchF.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                val q = s?.toString() ?: ""
                searchTask?.let { mainHandler.removeCallbacks(it) }
                val task = Runnable {
                    if (q != searchQuery) {
                        searchQuery = q
                        itemsVisible = ListPaging.PAGE_SIZE
                        refreshList()
                    }
                }
                searchTask = task
                mainHandler.postDelayed(task, UiPerf.SEARCH_DEBOUNCE_MS)
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        addView(searchF)
        addView(chipsHolder)
        buildChips()

        // F5: sortowanie listy (wybor zapisywany)
        val sortSp = spinner(ItemSort.ALL, sortMode)
        var sortInitialized = false
        sortSp.onItemSelectedListener =
            object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(
                    p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long
                ) {
                    if (!sortInitialized) { sortInitialized = true; return }
                    val chosen = ItemSort.ALL.getOrElse(pos) { ItemSort.DEFAULT }
                    if (chosen != sortMode) {
                        sortMode = chosen
                        prefs.edit().putString("sort_mode", sortMode).apply()
                        itemsVisible = ListPaging.PAGE_SIZE
                        refreshList()
                    }
                }
                override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
            }
        labeled(this, "Sortowanie", sortSp)

        // Pusty magazyn: tylko wielki przycisk w karcie pustego stanu.
        // Po dodaniu pierwszej rzeczy: tylko ten gorny przycisk.
        if (AddButtonVisibility.showRegularAdd(items.size)) {
            addView(btn("Dodaj rzecz", iconKind = "plus") {
                editingItem = null; subScreen = "formularz"; render()
            })
        }
        addView(listContainer)
        refreshList()
    }


    // ------------------------------------------------------------ szczegóły rzeczy (v1.2)

    private fun itemDetailScreen(): View = screenScroll {
        val item = detailItem?.takeIf { d -> items.any { it.id == d.id } }
        header(this, "Szczegóły rzeczy")
        if (item == null) {
            addView(tv("Rzecz już nie istnieje.", 15f, textMuted))
            addView(btn("Wróć", primary = false) { subScreen = null; render() })
            return@screenScroll
        }
        if (item.photoFile.isNotBlank()) {
            val iv = ImageView(this@MainActivity).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                contentDescription = "Zdjęcie: ${item.name}"
                background = rounded(surface2, 18, stroke)
                layoutParams = LinearLayout.LayoutParams(-1, dp(260)).apply {
                    bottomMargin = dp(14)
                }
            }
            addView(iv)
            loadPhotoAsync(iv, item.photoFile, ThumbSpec.PHOTO_MAX_PX)
        }
        val c = card()
        c.addView(tv(listOf(item.brand, item.name).filter { it.isNotBlank() }
            .joinToString(" ").ifBlank { "Bez nazwy" }, 20f, textMain, bold = true))
        fun line(label: String, value: String) {
            if (value.isBlank()) return
            val r = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(7), 0, 0)
            }
            r.addView(tv(label, 13.5f, textMuted), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(tv(value, 14.5f, textMain, bold = true))
            c.addView(r)
        }
        line("Status", item.status)
        line("Kategoria", item.category)
        line("Rozmiar", item.size)
        line("Stan", item.condition)
        line("Kolor", item.color)
        line("Źródło zakupu", item.source)
        line("Miejsce przechowywania", item.storage)
        line("Cena zakupu", Fmt.zl(item.buyPrice))
        line("Koszty własne", Fmt.zl(item.costs))
        line("Promocja", Fmt.zl(item.promotion))
        line("Cena wystawienia", Fmt.zl(item.listPrice))
        if (item.sellPrice > 0) line("Cena sprzedaży", Fmt.zl(item.sellPrice))
        line("Zysk", Fmt.zl(item.profit))
        if (item.listedAt > 0) line("Wystawiono", Fmt.dateStr(item.listedAt) +
            " (${item.daysListed()} dni)")
        if (item.soldAt > 0) line("Sprzedano", Fmt.dateStr(item.soldAt))
        if (item.notes.isNotBlank()) line("Notatki", item.notes)
        addView(c)

        if (item.priceHistory.isNotEmpty()) {
            val hc = card()
            hc.addView(tv("Historia ceny wystawienia", 16f, textMain, bold = true))
            PriceHistoryPreview.label(item)?.let { history ->
                hc.addView(tv(history, 15f, goldLight, bold = true)
                    .apply { setPadding(0, dp(8), 0, 0) })
            }
            for (h in item.priceHistory) {
                hc.addView(tv("${Fmt.dateStr(h.at)} — ${Fmt.zl(h.price)}",
                    14f, textMuted).apply { setPadding(0, dp(6), 0, 0) })
            }
            addView(hc)
        }
        if (item.isStale14()) {
            val advice = StaleAction.advice(item)
            val ac = card()
            ac.addView(tv("Zalegające ogłoszenie — co zrobić?", 16f, amber, bold = true))
            ac.addView(tv(
                "Wystawione ${item.daysListed()} dni. Podpowiedź: obniż do " +
                    "${Fmt.zl(advice.suggestedPrice)} (zysk ${Fmt.zl(advice.profitAtSuggested)}; " +
                    "cena minimalna ${Fmt.zl(advice.minPrice)}). Albo odśwież ogłoszenie: " +
                    StaleAction.refreshChecklist.joinToString("; ") + ".",
                13.5f, textMuted).apply { setPadding(0, dp(8), 0, 0) })
            addView(ac)
        }
        if (item.listingUrl.isNotBlank()) {
            addView(btn("Otwórz link do ogłoszenia", primary = false, iconKind = "share") {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(item.listingUrl)))
                } catch (e: Exception) { toast("Nie udało się otworzyć linku") }
            })
        }
        addView(btn("Edytuj rzecz", iconKind = "pen") {
            editingItem = item; formPhotoFile = item.photoFile
            subScreen = "formularz"; render()
        })
        addView(btn("Wróć", primary = false) { subScreen = null; detailItem = null; render() })
    }

    // ------------------------------------------------------------ zdjęcia rzeczy (v1.2)

    private val reqPickPhoto = 104
    private val reqCameraPhoto = 105
    private val reqImportCsv = 106

    private fun photosDir(): java.io.File =
        java.io.File(filesDir, "photos").apply { mkdirs() }

    /** Galeria przez photo picker (Android 13+) albo dokument - bez uprawnienia do galerii. */
    private fun pickPhoto() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= 33) {
                Intent(MediaStore.ACTION_PICK_IMAGES).apply { type = "image/*" }
            } else {
                Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "image/*"
                }
            }
            startActivityForResult(intent, reqPickPhoto)
        } catch (e: Exception) {
            toast("Nie udało się otworzyć galerii")
        }
    }

    /** Aparat: zdjecie trafia do pliku aplikacji przez FileProvider. */
    private fun takePhoto() {
        try {
            val file = java.io.File(photosDir(), "tmp_${System.currentTimeMillis()}.jpg")
            pendingCameraFile = file
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply {
                putExtra(MediaStore.EXTRA_OUTPUT, uri)
                addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(intent, reqCameraPhoto)
        } catch (e: Exception) {
            toast("Nie udało się otworzyć aparatu")
        }
    }

    /** Kompresuje zdjecie (maks. 1024 px, JPEG) + miniatura 320 px (O2).
     *  Zwraca nazwe pliku. */
    private fun savePhotoCompressed(source: Bitmap): String? = try {
        val maxDim = ThumbSpec.PHOTO_MAX_PX
        val scale = minOf(1f, maxDim.toFloat() / maxOf(source.width, source.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(
            source, (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1), true) else source
        val name = "item_${System.currentTimeMillis()}.jpg"
        java.io.FileOutputStream(java.io.File(photosDir(), name)).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 80, out)
        }
        // miniatura do listy rzeczy
        val thumbScale = minOf(1f, ThumbSpec.THUMB_MAX_PX.toFloat() /
            maxOf(bmp.width, bmp.height))
        val thumb = if (thumbScale < 1f) Bitmap.createScaledBitmap(
            bmp, (bmp.width * thumbScale).toInt().coerceAtLeast(1),
            (bmp.height * thumbScale).toInt().coerceAtLeast(1), true) else bmp
        java.io.FileOutputStream(
            java.io.File(photosDir(), ThumbSpec.thumbFileName(name))).use { out ->
            thumb.compress(Bitmap.CompressFormat.JPEG, 70, out)
        }
        name
    } catch (e: Exception) { null }

    private fun setFormPhoto(fileName: String) {
        // usun poprzednie zdjecie robocze, jesli nie nalezy do edytowanej rzeczy
        if (formPhotoFile.isNotBlank() && formPhotoFile != fileName &&
            formPhotoFile != editingItem?.photoFile) {
            deletePhotoFiles(formPhotoFile)
        }
        formPhotoFile = fileName
        photoPreview?.let { iv ->
            if (fileName.isBlank()) iv.visibility = View.GONE
            else {
                iv.visibility = View.VISIBLE
                loadPhotoAsync(iv, fileName, ThumbSpec.PHOTO_MAX_PX)
            }
        }
    }

    private fun itemFormScreen(): View = screenScroll {
        val existing = editingItem?.takeIf { draft -> items.any { it.id == draft.id } }
        val draft = editingItem ?: Item()
        header(this, if (existing != null) "Edytuj rzecz" else "Nowa rzecz")

        val nameF = input("np. Kurtka jeansowa", draft.name)
        val brandF = autoInput("np. Reserved", draft.brand, AutoComplete.brands(items))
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
        val sourceF = autoInput("np. lumpeks, wyprzedaż, własna szafa", draft.source,
            AutoComplete.sources(items))
        val storageF = autoInput("np. pudełko 2, półka w szafie", draft.storage,
            AutoComplete.storages(items))
        val urlF = input("link do ogłoszenia (tylko zapisywany)", draft.listingUrl)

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

        val photoCard = card()
        photoCard.addView(tv("Zdjęcie rzeczy", 17f, textMain, bold = true)
            .apply { setPadding(0, 0, 0, dp(8)) })
        val preview = ImageView(this@MainActivity).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = "Podgląd zdjęcia rzeczy"
            layoutParams = LinearLayout.LayoutParams(-1, dp(200)).apply {
                bottomMargin = dp(10)
            }
            val initialPhoto = formPhotoFile.ifBlank { draft.photoFile }
            if (initialPhoto.isBlank()) visibility = View.GONE
        }
        photoPreview = preview
        val initialPhoto = formPhotoFile.ifBlank { draft.photoFile }
        if (initialPhoto.isNotBlank()) {
            loadPhotoAsync(preview, initialPhoto, ThumbSpec.PHOTO_MAX_PX)
        }
        photoCard.addView(preview)
        photoCard.addView(row(
            smallBtn("Aparat", "camera") { takePhoto() },
            smallBtn("Galeria", "image") { pickPhoto() }
        ).apply { (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(10) })
        photoCard.addView(smallBtn("Usuń zdjęcie", "trash") { setFormPhoto("") })
        photoCard.addView(tv(
            "Zdjęcie zostaje tylko na telefonie (skompresowane). Do kopii zapasowej " +
                "dołączysz je opcjonalnie przy eksporcie.",
            12f, textMuted).apply { setPadding(0, dp(10), 0, 0) })
        addView(photoCard)

        val rest = card()
        rest.addView(tv("Status i paczka", 17f, textMain, bold = true).apply { setPadding(0, 0, 0, dp(4)) })
        labeled(rest, "Status", statusSp)
        labeled(rest, "Rozmiar paczki", parcelSp)
        labeled(rest, "Źródło zakupu", sourceF)
        labeled(rest, "Miejsce przechowywania", storageF)
        labeled(rest, "Link do ogłoszenia", urlF)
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
            item.source = sourceF.text.toString().trim()
            item.storage = storageF.text.toString().trim()
            item.listingUrl = urlF.text.toString().trim()
            if (existing != null && kotlin.math.abs(existing.listPrice - item.listPrice) > 0.005) {
                PriceHistory.record(item, existing.listPrice)
            }
            if (item.listPrice > 0) PriceHistory.record(item, item.listPrice)
            // zdjecie: usun stare, jesli zastapione/usuwane
            if (item.photoFile.isNotBlank() && item.photoFile != formPhotoFile) {
                deletePhotoFiles(item.photoFile)
            }
            item.photoFile = formPhotoFile
            formPhotoFile = ""
            photoPreview = null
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
            if (formPhotoFile.isNotBlank() && formPhotoFile != editingItem?.photoFile) {
                deletePhotoFiles(formPhotoFile)
            }
            formPhotoFile = ""
            photoPreview = null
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

        val brandF = autoInput("np. Zara", "", AutoComplete.brands(items))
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
        // Generator v2 (rozbudowane): ton, stala stopka, wymiary per kategoria
        val toneSp = spinner(ListingGenV2.TONES,
            prefs.getString("gen_tone", ListingGenV2.TONE_SALES)
                ?: ListingGenV2.TONE_SALES)
        val footerF = input("np. Wysyłam w 24 h, paczka starannie zapakowana.",
            prefs.getString("gen_footer", "") ?: "", multiline = true)
        val hintsHolder = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
        }
        fun refreshHints() {
            hintsHolder.removeAllViews()
            val hints = ListingGenV2.dimensionHints(catSp.selectedItem.toString())
            hintsHolder.addView(tv(
                "Wymiary do zmierzenia (${catSp.selectedItem}): " +
                    hints.joinToString(", ") + ". Wpisz je w polu Wymiary powyżej.",
                13f, textMuted).apply { setPadding(dp(2), dp(4), 0, dp(10)) })
        }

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

        sectionTitle(this, "Rozbudowane dane")
        if (isUnlocked()) {
            unlockStatusCard()?.let { addView(it) }
            val v2form = card()
            v2form.addView(tv("Generator v2", 17f, textMain, bold = true)
                .apply { setPadding(0, 0, 0, dp(4)) })
            labeled(v2form, "Ton opisu v2", toneSp)
            labeled(v2form, "Stała stopka sprzedawcy (zapisywana)", footerF)
            v2form.addView(hintsHolder)
            addView(v2form)
            refreshHints()
            catSp.onItemSelectedListener =
                object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onItemSelected(
                        p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long
                    ) = refreshHints()
                    override fun onNothingSelected(
                        p: android.widget.AdapterView<*>?) {}
                }
        } else {
            addView(unlockCard(
                "Generator v2",
                "Ton opisu (krótki / sprzedażowy / rzeczowy), słowa kluczowe " +
                    "per kategoria, podpowiedzi wymiarów do zmierzenia i stała " +
                    "stopka sprzedawcy.\n\n" +
                    "Podstawowy generator (tytuł + pełny opis) działa zawsze za darmo."
            ))
        }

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
            if (isUnlocked()) {
                val tone = toneSp.selectedItem.toString()
                prefs.edit()
                    .putString("gen_tone", tone)
                    .putString("gen_footer", footerF.text.toString())
                    .apply()
                val descV2 = ListingGenV2.description(
                    inp, tone, footerF.text.toString())
                val labelRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(14), 0, dp(6))
                }
                labelRow.addView(tv("Opis v2 (ton: $tone)", 15f, goldLight, bold = true),
                    LinearLayout.LayoutParams(0, -2, 1f))
                labelRow.addView(chip("${descV2.length} znaków", textMuted))
                resultCard.addView(labelRow)
                resultCard.addView(tv(descV2, 14f, textMain).apply {
                    background = rounded(surface2, 18, stroke)
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                })
                val btnRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    setPadding(0, dp(10), 0, 0)
                }
                btnRow.addView(smallBtn("Kopiuj opis v2", "copy") {
                    copyText("Opis v2", descV2)
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(10) })
                btnRow.addView(smallBtn("Udostępnij", "share") { shareText(descV2) },
                    LinearLayout.LayoutParams(0, -2, 1f))
                resultCard.addView(btnRow)
            }
            if (!isUnlocked()) {
                resultCard.addView(tv(
                    "Generator premium (dodatkowe tytuły, opis krótki i generator v2) " +
                        "jest częścią rozbudowanych danych.",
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
        updateBanner()?.let { addView(it) }
        unlockStatusCard()?.let { addView(it) }
        addView(menuRow("percent", "Ocena oferty",
            "Czy znalezioną ofertę opłaca się kupić i odsprzedać?", green) {
            subScreen = "ocena"; render()
        })
        addView(menuRow("chart", "Statystyki szczegółowe",
            "Wykresy, najlepszy flip i licznik roczny (rozbudowane dane)") {
            subScreen = "statystyki"; render()
        })
        addView(menuRow("flame", "Plan akcji dla zalegających",
            "Obniż / odśwież / zestaw / Podbicie (rozbudowane dane)", amber) {
            subScreen = "plan_zalegajacych"; render()
        })
        // F1: mini-status DAC7 za darmo takze w Wieciej
        addView(miniDacCard())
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
        // Kopia zapasowa i import sa darmowe: bezpieczenstwo danych
        // nie jest za paywallem reklamowym.
        addView(menuRow("download", "Kopia zapasowa (eksport JSON) — za darmo",
            "Plik z wszystkimi rzeczami, opcjonalnie ze zdjęciami", blue) { exportBackup() })
        addView(menuRow("box", "Przywróć kopię zapasową (import JSON)",
            "Wczytaj wcześniej zapisany plik (też ze starszej wersji)", violet) { importBackup() })
        addView(menuRow("download", "Importuj rzeczy z CSV (arkusz)",
            "Excel / Google Sheets: podgląd i mapowanie kolumn", green) { importCsv() })
        if (isUnlocked()) {
            addView(menuRow("download", "Eksportuj rzeczy do CSV",
                "Arkusz z magazynem i zyskami", green) { exportCsv() })
        } else {
            addView(unlockCard(
                "Eksport CSV",
                "Rozbudowane dane: eksport magazynu do arkusza CSV. " +
                    "Kopia zapasowa JSON i import zawsze działają za darmo."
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

        sectionTitle(this, "Wsparcie")
        val supportCard = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = gradientDrawable(
                intArrayOf(Color.parseColor("#241B04"), surface), 26, goldDeep)
            setPadding(dp(18), dp(16), dp(18), dp(16))
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) }
        }
        supportCard.addView(tv(SupportAd.TITLE, 16f, goldLight, bold = true))
        supportCard.addView(tv(SupportAd.DESCRIPTION, 14f, textMuted).apply {
            setPadding(0, dp(6), 0, dp(14))
        })
        supportCard.addView(btn("Obejrzyj reklamę i wesprzyj twórcę", iconKind = "star") {
            requestSupport()
        })
        addView(supportCard)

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
        c.addView(tv("ZyskFlip 1.4", 16f, goldLight, bold = true))
        c.addView(tv(
            "Klasyczne dane zawsze za darmo i bez limitu (w tym kopia zapasowa). " +
                "Rozbudowane dane odblokowujesz jedną reklamą z nagrodą na 24 godziny; " +
                "gdy reklama jest niedostępna, aplikacja zaproponuje awaryjne darmowe " +
                "odblokowanie. Jedyna reklama w aplikacji to pełnoekranowa " +
                "reklama z nagrodą, pokazywana tylko po Twoim tapnięciu " +
                "(odblokowanie albo dobrowolne wsparcie twórcy w tej zakładce) — " +
                "bez bannerów i wyskakujących reklam.",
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
                "Twoje rzeczy, zdjęcia rzeczy i ustawienia zostają lokalnie na telefonie — " +
                "aplikacja nie ma konta i nie wysyła ich na żaden serwer. Link do ogłoszenia " +
                "jest tylko zapisywany, aplikacja nie pobiera jego treści. Przypomnienia " +
                "o wysyłce i widżet działają lokalnie. Raz dziennie aplikacja może sprawdzić " +
                "plik wersji na GitHub Pages, czy jest aktualizacja (bez Twoich danych). " +
                "Rozbudowane dane odblokowujesz reklamą z nagrodą (Start.io / Google AdMob), " +
                "pokazywaną tylko po Twoim tapnięciu. " +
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
                "Wykres zysku wg miesięcy, zysk wg kategorii i źródła zakupu " +
                    "(ranking), cele i prognoza miesiąca, plan akcji dla zalegających, " +
                    "średni czas sprzedaży, najlepszy i najsłabszy flip oraz szczegóły " +
                    "licznika rocznego DAC7.\n\n" +
                    "Przykład (dane przykładowe): grudzień +412,50 zł, najlepszy flip +86,00 zł.\n\n" +
                    "Podstawowe liczby i mini-status DAC7 (liczba i suma sprzedaży " +
                    "w roku) zawsze widzisz za darmo na Pulpicie."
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
        // Rozbudowane: ranking zrodel zakupu (bez statystyk wg marki)
        val sourceRanking = SourceStats.ranking(items)
        if (sourceRanking.isNotEmpty()) {
            sectionTitle(this, "Zysk wg źródła zakupu (ranking)")
            val c = card()
            val maxSrc = max(1.0, sourceRanking.maxOf { abs(it.profit) })
            sourceRanking.forEachIndexed { idx, src ->
                val r = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dp(6), 0, 0)
                }
                r.addView(tv("${idx + 1}. ${src.source}", 14.5f, textMain, bold = true),
                    LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(tv(Fmt.zl(src.profit), 15f, profitColor(src.profit),
                    bold = true))
                c.addView(r)
                c.addView(tv(
                    "Sprzedane: ${src.soldCount} • niesprzedane: ${src.unsoldCount} • " +
                        "śr. zysk ${Fmt.zl(src.avgProfit)}" +
                        (src.avgDaysToSell?.let {
                            " • śr. czas sprzedaży ${Fmt.pct(it).removeSuffix("%")} dni"
                        } ?: "") +
                        (src.sellThroughPct?.let {
                            " • sprzedano ${Fmt.pct(it)} rzeczy"
                        } ?: ""),
                    12.5f, textMuted).apply { setPadding(0, dp(3), 0, 0) })
                c.addView(progressBar((abs(src.profit) / maxSrc).toFloat(),
                    if (src.profit >= 0) gold else red).apply {
                    (layoutParams as LinearLayout.LayoutParams).bottomMargin = dp(6)
                })
            }
            c.addView(tv(
                "Ranking liczy tylko rzeczy zapisane w aplikacji. Źródło wpisujesz " +
                    "przy rzeczy (np. lumpeks, wyprzedaż, własna szafa).",
                12f, textMuted).apply { setPadding(0, dp(8), 0, 0) })
            addView(c)
        }
        // Rozbudowane: cele sprzedazowe + prognoza miesiaca (szacunek)
        sectionTitle(this, "Cele i prognoza miesiąca")
        val goalCard = card()
        val forecast = Forecast.monthProfit(items)
        val basicNow = BasicStatsCalc.compute(items)
        val goalProfitF = input("np. 500",
            prefs.getString("goal_profit", "") ?: "", numeric = true)
        val goalSalesF = input("np. 20",
            prefs.getString("goal_sales", "") ?: "", numeric = true)
        goalCard.addView(row(
            labeledField("Cel zysku / miesiąc (zł)", goalProfitF),
            labeledField("Cel sprzedaży / miesiąc", goalSalesF)
        ))
        goalCard.addView(smallBtn("Zapisz cele", "check") {
            prefs.edit()
                .putString("goal_profit", goalProfitF.text.toString())
                .putString("goal_sales", goalSalesF.text.toString())
                .apply()
            render(); toast("Zapisano cele")
        }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2)
                .apply { bottomMargin = dp(10) }
        })
        val goalProfit = Fmt.parse(prefs.getString("goal_profit", "") ?: "")
        val goalSales = Fmt.parse(prefs.getString("goal_sales", "") ?: "")
        if (goalProfit > 0) {
            val prog = Goals.progress(forecast.realized, goalProfit)
            goalCard.addView(tv(
                "Zysk: ${Fmt.zl(forecast.realized)} z ${Fmt.zl(goalProfit)}" +
                    if (prog.reached) " — cel osiągnięty!"
                    else " — brakuje ${Fmt.zl(prog.remaining)}",
                14.5f, goldLight, bold = true))
            goalCard.addView(progressBar(prog.fraction,
                if (prog.reached) green else gold))
        }
        if (goalSales > 0) {
            val prog = Goals.progress(basicNow.soldThisMonth.toDouble(), goalSales)
            goalCard.addView(tv(
                "Sprzedaże: ${basicNow.soldThisMonth} z ${goalSales.toInt()}" +
                    if (prog.reached) " — cel osiągnięty!"
                    else " — brakuje ${prog.remaining.toInt()}",
                14.5f, goldLight, bold = true).apply { setPadding(0, dp(10), 0, 0) })
            goalCard.addView(progressBar(prog.fraction,
                if (prog.reached) green else gold))
        }
        goalCard.addView(tv(
            "Prognoza zysku miesiąca (szacunkowo): przy obecnym tempie " +
                "(${Fmt.zl(forecast.pacePerDay)}/dzień, dzień " +
                "${forecast.dayOfMonth}/${forecast.daysInMonth}) domkniesz miesiąc " +
                "na ok. ${Fmt.zl(forecast.projected)}. Przewidywany zysk " +
                "z wystawionych rzeczy: ${Fmt.zl(forecast.listedExpected)}. " +
                "To szacunek na podstawie Twoich danych, nie gwarancja zarobku.",
            13.5f, textMuted).apply { setPadding(0, dp(12), 0, 0) })
        addView(goalCard)
        if (StalePlan.plan(items).isNotEmpty()) {
            addView(btn("Plan akcji dla zalegających (${StalePlan.plan(items).size})",
                primary = false, iconKind = "flame") {
                subScreen = "plan_zalegajacych"; render()
            })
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
        val eurRate = prefs.getString("eur_rate", "")?.let { Fmt.parse(it) }
            ?.takeIf { it > 0 } ?: Dac7.DEFAULT_EUR_RATE
        val dacStatus = Dac7.status(items, eurRate)
        val dac = card()
        dac.addView(tv("Licznik roczny DAC7", 16f, textMain, bold = true))
        dac.addView(tv(
            "${dacStatus.yearCount} sprzedaży • suma ${Fmt.zl(dacStatus.yearSumZl)}",
            21f, goldLight, bold = true
        ).apply { setPadding(0, dp(8), 0, dp(8)) })
        dac.addView(tv("Próg 1: co najmniej 30 sprzedaży w roku " +
            "(${dacStatus.yearCount}/30)", 13.5f,
            if (dacStatus.countReached) red else textMuted, bold = dacStatus.countReached))
        dac.addView(progressBar(dacStatus.countFraction,
            if (dacStatus.countReached) red else gold))
        dac.addView(tv("Próg 2: ponad 2000 EUR przychodu w roku " +
            "(ok. ${Fmt.zl(dacStatus.sumThresholdZl)} przy kursie " +
            "${numStr(dacStatus.eurRate)} zł/EUR)", 13.5f,
            if (dacStatus.sumReached) red else textMuted, bold = dacStatus.sumReached)
            .apply { setPadding(0, dp(8), 0, 0) })
        dac.addView(progressBar(dacStatus.sumFraction,
            if (dacStatus.sumReached) red else gold))
        if (dacStatus.anyReached) dac.addView(tv(
            "Jeden z progów DAC7 jest osiągnięty według rzeczy zapisanych w aplikacji. " +
                "Platforma może zaraportować Twoją sprzedaż do urzędu skarbowego. " +
                "Sam raport nie oznacza automatycznie podatku.",
            13.5f, red, bold = true).apply { setPadding(0, dp(10), 0, 0) })
        val rateF = input("kurs EUR (zł), np. 4,30", numStr(eurRate), numeric = true)
        labeled(dac, "Kurs EUR do przeliczenia progu (edytowalny)", rateF)
        dac.addView(smallBtn("Zapisz kurs EUR", "check") {
            val v = Fmt.parse(rateF.text.toString())
            if (v > 0) {
                prefs.edit().putString("eur_rate", numStr(v)).apply()
                render(); toast("Zapisano kurs EUR")
            } else toast("Podaj poprawny kurs")
        })
        dac.addView(tv(
            "Informacyjnie: w ramach przepisów DAC7 platformy takie jak Vinted raportują " +
                "sprzedających, którzy w roku kalendarzowym dokonają co najmniej 30 sprzedaży " +
                "lub przekroczą 2000 EUR przychodu. Licznik liczy tylko rzeczy zapisane " +
                "w tej aplikacji — jeśli sprzedajesz też poza nią, rzeczywiste liczby mogą " +
                "być wyższe.\n\n" +
                "Działalność nierejestrowana (wyłącznie informacyjnie): w 2026 r. limit " +
                "przychodu należnego to ${Fmt.zl(Dac7.UNREGISTERED_QUARTER_LIMIT_2026)} " +
                "na kwartał; suma Twojej sprzedaży w tym kwartale wg aplikacji: " +
                "${Fmt.zl(dacStatus.quarterSumZl)}. Przekroczenie limitu i zasady " +
                "działalności nierejestrowanej mają dodatkowe warunki.\n\n" +
                "To nie jest porada podatkowa ani prawna i nie zastępuje konsultacji " +
                "z księgowym lub doradcą podatkowym. Aplikacja nie liczy podatku za Ciebie.",
            13f, textMuted
        ).apply { setPadding(0, dp(12), 0, 0) })
        addView(dac)
        addView(btn("Wróć", primary = false) { subScreen = null; render() })
    }

    // ------------------------------------------------------------ plan akcji (rozbudowane)

    private fun stalePlanScreen(): View = screenScroll {
        header(this, "Plan akcji dla zalegających",
            "Ogłoszenia wystawione ponad 14 dni. Akcje wykonujesz ręcznie na Vinted — " +
                "aplikacja niczego nie zmienia automatycznie.")
        if (!isUnlocked()) {
            addView(unlockCard(
                "Plan akcji dla zalegających",
                "Zbiorczy plan: obniż do konkretnej ceny (z szacowanym zyskiem), " +
                    "odśwież ogłoszenie, połącz w zestaw, rozważ Podbicie.\n\n" +
                    "Podstawowe ostrzeżenie o zalegających na Pulpicie działa " +
                    "zawsze za darmo."
            ))
            addView(btn("Wróć", primary = false) { subScreen = null; render() })
            return@screenScroll
        }
        unlockStatusCard()?.let { addView(it) }
        val stalePlan = StalePlan.plan(items)
        if (stalePlan.isEmpty()) {
            val c = card()
            c.addView(tv("Brak zalegających ogłoszeń", 17f, green, bold = true))
            c.addView(tv(
                "Żadna wystawiona rzecz nie zalega ponad 14 dni. Tak trzymać!",
                14f, textMuted).apply { setPadding(0, dp(8), 0, 0) })
            addView(c)
        }
        for (entry in stalePlan) {
            val item = entry.item
            val c = card()
            val head = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            head.addView(tv(
                listOf(item.brand, item.name).filter { it.isNotBlank() }
                    .joinToString(" ").ifBlank { "Bez nazwy" },
                16.5f, textMain, bold = true), LinearLayout.LayoutParams(0, -2, 1f))
            head.addView(chip("${entry.days} dni",
                if (entry.days > 30) red else amber))
            c.addView(head)
            c.addView(tv(
                "Cena ${Fmt.zl(item.listPrice)} • koszty ${Fmt.zl(item.totalCosts)} • " +
                    "zysk teraz ${Fmt.zl(item.profit)}",
                13f, textMuted).apply { setPadding(0, dp(8), 0, dp(4)) })
            for (action in entry.actions) {
                c.addView(tv("• $action", 14f, textMain)
                    .apply { setPadding(0, dp(5), 0, 0) })
            }
            val btnRow = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(14), 0, 0)
            }
            if (entry.advice.discountPct > 0.5) {
                btnRow.addView(smallBtn(
                    "Obniż do ${Fmt.zl(entry.advice.suggestedPrice)}", "percent") {
                    PriceHistory.record(item, item.listPrice)
                    item.listPrice = entry.advice.suggestedPrice
                    PriceHistory.record(item, item.listPrice)
                    saveItems(); render()
                    toast("Nowa cena w magazynie — zmień ją też w ogłoszeniu na Vinted")
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = dp(10) })
            }
            btnRow.addView(smallBtn("Odśwież: checklista", "check") {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Odśwież ogłoszenie")
                    .setMessage(StaleAction.refreshChecklist
                        .joinToString("\n") { "• $it" } +
                        "\n\nZmiany wprowadź ręcznie w ogłoszeniu na Vinted.")
                    .setPositiveButton("OK", null)
                    .show()
            }, LinearLayout.LayoutParams(0, -2, 1f))
            c.addView(btnRow)
            val others = stalePlan.map { it.item }.filter { it.id != item.id }
            if (others.isNotEmpty()) {
                c.addView(smallBtn("Pomysł na zestaw: kopiuj tekst", "copy") {
                    val names = (listOf(item) + others.take(2)).joinToString(", ") {
                        listOf(it.brand, it.name).filter { n -> n.isNotBlank() }
                            .joinToString(" ")
                    }
                    copyText("Zestaw",
                        "Zestaw: $names. Przy zakupie zestawu z mojej szafy " +
                            "chętnie zrobię rabat — dodaj rzeczy do zestawu " +
                            "na Vinted, a rabat naliczy się przy zamówieniu.")
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(-1, -2)
                        .apply { topMargin = dp(10) }
                })
            }
            addView(c)
        }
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
    /**
     * Planuje lokalne przypomnienia dla rzeczy "Sprzedane – do wysyłki"
     * i ANULUJE alarmy wszystkich pozostałych (O7: po zmianie statusu
     * na Wysłane/Zakończone, usunięciu rzeczy, imporcie kopii itd.).
     * Zaplanowane ID trzymamy w preferencjach, żeby anulować też alarmy
     * rzeczy, których już nie ma w magazynie. Bez serwera.
     */
    private fun rescheduleReminders(source: List<Item> = items) {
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
            val previousIds = (prefs.getString("reminder_scheduled_ids", "") ?: "")
                .split(",").mapNotNull { it.trim().toLongOrNull() }.toSet()
            val plan = ReminderSync.plan(previousIds, source, enabled)

            fun pendingIntent(item: Item?, itemId: Long, idx: Int): PendingIntent {
                val intent = Intent(this, ReminderReceiver::class.java).apply {
                    if (item != null) {
                        putExtra("title", "Nadaj paczkę: " +
                            listOf(item.brand, item.name).filter { it.isNotBlank() }
                                .joinToString(" ").ifBlank { "rzecz" })
                        putExtra("text", "Termin nadania: " +
                            Fmt.dateStr(ShipDeadline.deadline(item.soldAt)) +
                            " (5 dni roboczych od sprzedaży)")
                    }
                    putExtra("id", ReminderSync.requestCode(itemId, idx))
                }
                return PendingIntent.getBroadcast(
                    this, ReminderSync.requestCode(itemId, idx), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            }

            // Anulowanie: rzeczy spoza statusu do wysyłki i usunięte.
            for (itemId in plan.cancelIds) {
                for (idx in 0..1) am.cancel(pendingIntent(null, itemId, idx))
            }
            // Planowanie: tylko rzeczy do wysyłki z przyszłymi terminami.
            val scheduled = mutableListOf<Long>()
            if (enabled) {
                for (item in source.filter { it.id in plan.scheduleIds }) {
                    val times = ReminderPlan.reminderTimes(item.soldAt)
                    times.forEachIndexed { idx, time ->
                        am.setAndAllowWhileIdle(
                            AlarmManager.RTC_WAKEUP, time,
                            pendingIntent(item, item.id, idx))
                    }
                    if (times.isNotEmpty()) scheduled += item.id
                }
            }
            prefs.edit()
                .putString("reminder_scheduled_ids", scheduled.joinToString(","))
                .apply()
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
        val hasPhotos = items.any { it.photoFile.isNotBlank() }
        if (!hasPhotos) {
            startBackupExport(includePhotos = false)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Kopia zapasowa (za darmo)")
            .setMessage(
                "Dołączyć zdjęcia rzeczy do pliku kopii? Plik będzie większy, " +
                    "ale po przywróceniu zdjęcia wrócą do magazynu."
            )
            .setPositiveButton("Ze zdjęciami") { _, _ -> startBackupExport(true) }
            .setNegativeButton("Bez zdjęć") { _, _ -> startBackupExport(false) }
            .show()
    }

    private fun startBackupExport(includePhotos: Boolean) {
        if (includePhotos) {
            for (item in items) {
                item.photoData = try {
                    val f = java.io.File(photosDir(), item.photoFile)
                    if (item.photoFile.isNotBlank() && f.exists())
                        android.util.Base64.encodeToString(f.readBytes(),
                            android.util.Base64.NO_WRAP) else ""
                } catch (e: Exception) { "" }
            }
        }
        pendingExport = BackupJson.encode(items, includePhotos)
        for (item in items) item.photoData = ""
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/json"
            putExtra(Intent.EXTRA_TITLE, "zyskflip-kopia.json")
        }
        startActivityForResult(intent, reqExportJson)
    }

    private fun importCsv() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        startActivityForResult(intent, reqImportCsv)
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
        if (resultCode != RESULT_OK) {
            if (requestCode == reqCameraPhoto) {
                pendingCameraFile?.delete(); pendingCameraFile = null
            }
            return
        }
        if (requestCode == reqPickPhoto) {
            val uri = data?.data ?: return
            try {
                val bmp = decodeSampledStream(
                    { contentResolver.openInputStream(uri) },
                    ThumbSpec.PHOTO_MAX_PX)
                val name = bmp?.let { savePhotoCompressed(it) }
                if (name != null) { setFormPhoto(name); toast("Dodano zdjęcie") }
                else toast("Nie udało się wczytać zdjęcia")
            } catch (e: Exception) {
                toast("Nie udało się wczytać zdjęcia")
            }
            return
        }
        if (requestCode == reqCameraPhoto) {
            try {
                val f = pendingCameraFile
                val bmp = f?.takeIf { it.exists() }?.let {
                    decodeSampledFile(it, ThumbSpec.PHOTO_MAX_PX)
                }
                val name = bmp?.let { savePhotoCompressed(it) }
                f?.delete()
                if (name != null) { setFormPhoto(name); toast("Dodano zdjęcie") }
                else toast("Nie udało się zapisać zdjęcia")
            } catch (e: Exception) {
                toast("Nie udało się zapisać zdjęcia")
            } finally {
                pendingCameraFile = null
            }
            return
        }
        val uri: Uri = data?.data ?: return
        try {
            when (requestCode) {
                reqExportCsv, reqExportJson -> {
                    val text = pendingExport ?: return
                    contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    }
                    if (requestCode == reqExportJson) {
                        prefs.edit().putLong("last_backup_at",
                            System.currentTimeMillis()).apply()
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
                                // zdjecia z kopii: zapisz pliki lokalnie
                                for (item in imported) {
                                    if (item.photoData.isNotEmpty()) {
                                        try {
                                            val bytes = android.util.Base64.decode(
                                                item.photoData, android.util.Base64.DEFAULT)
                                            val name = "item_${item.id}_" +
                                                "${System.currentTimeMillis()}.jpg"
                                            java.io.File(photosDir(), name)
                                                .writeBytes(bytes)
                                            item.photoFile = name
                                        } catch (e: Exception) {
                                            item.photoFile = ""
                                        }
                                        item.photoData = ""
                                    } else if (item.photoFile.isNotBlank() &&
                                        !java.io.File(photosDir(), item.photoFile).exists()) {
                                        item.photoFile = ""
                                    }
                                }
                                items = imported.toMutableList()
                                saveItems(); render()
                                toast("Przywrócono ${imported.size} rzeczy")
                            }
                            .setNegativeButton("Anuluj", null)
                            .show()
                    }
                }
                reqImportCsv -> {
                    val text = contentResolver.openInputStream(uri)?.use { input ->
                        input.readBytes().toString(Charsets.UTF_8)
                    } ?: return
                    val preview = CsvImport.parse(text)
                    if (preview == null || preview.items.isEmpty()) {
                        AlertDialog.Builder(this)
                            .setTitle("Import CSV")
                            .setMessage(
                                "Nie udało się odczytać arkusza. Pierwszy wiersz musi być " +
                                    "nagłówkiem z kolumną nazwy (np. nazwa;marka;cena_zakupu;" +
                                    "cena_wystawienia;status). Obsługiwane separatory: " +
                                    "średnik, przecinek, tabulator."
                            )
                            .setPositiveButton("OK", null)
                            .show()
                    } else {
                        val sampleNames = preview.items.take(5)
                            .joinToString("\n") { "• ${it.name}" }
                        AlertDialog.Builder(this)
                            .setTitle("Import CSV — podgląd")
                            .setMessage(
                                "Rozpoznane kolumny: ${preview.mappedColumns.joinToString(", ")}\n" +
                                    "Rzeczy do dodania: ${preview.items.size}" +
                                    (if (preview.skippedRows > 0)
                                        " (pominięto wierszy: ${preview.skippedRows})" else "") +
                                    "\n\n$sampleNames\n\n" +
                                    "Rzeczy zostaną DODANE do obecnego magazynu " +
                                    "(${items.size} rzeczy), nic nie zostanie usunięte."
                            )
                            .setPositiveButton("Dodaj ${preview.items.size} rzeczy") { _, _ ->
                                items.addAll(preview.items)
                                saveItems(); render()
                                toast("Dodano ${preview.items.size} rzeczy z CSV")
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
