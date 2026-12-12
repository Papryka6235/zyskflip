package pl.antoni.zyskflip

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import com.startapp.sdk.ads.banner.Banner
import com.startapp.sdk.ads.banner.BannerListener
import com.startapp.sdk.ads.nativead.NativeAdDetails
import com.startapp.sdk.ads.nativead.NativeAdPreferences
import com.startapp.sdk.ads.nativead.StartAppNativeAd
import com.startapp.sdk.adsbase.Ad
import com.startapp.sdk.adsbase.StartAppAd
import com.startapp.sdk.adsbase.StartAppSDK
import com.startapp.sdk.adsbase.adlisteners.AdDisplayListener
import com.startapp.sdk.adsbase.adlisteners.AdEventListener
import com.startapp.sdk.adsbase.adlisteners.VideoListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Dostawca reklam z nagroda Start.io (SDK 5.5.2, App ID w AdsConfig).
 * Glowne zrodlo w APK z GitHuba; AdMob jest zapasowy (WaterfallRewardedProvider).
 *
 * Zasady:
 * - TYLKO rewarded video, tylko po swiadomym tapnieciu uzytkownika.
 * - Splash i return ads WYLACZONE (meta-data w manifeście + disableSplash()
 *   + setReturnAdsEnabled(false)); brak autostitiali i reklam wyskakujacych samych.
 * - Inicjalizacja dopiero po zgodzie UMP/RODO; wybor uzytkownika przekazywany
 *   flaga "pas" (setUserConsent) - odmowa = reklamy niespersonalizowane.
 * - Nagroda wylacznie w onVideoCompleted (obejrzane do konca), dokladnie raz
 *   (RewardGate). Zamkniecie przed koncem = brak nagrody i brak fallbacku.
 * - Blad ladowania/wyswietlenia = onUnavailable (waterfall probuje AdMob).
 * NIGDY nie klikaj wlasnych prawdziwych reklam ani nie ogladaj ich dla nagrody;
 * do testow sluzy tryb testowy Start.io (AdsConfig.STARTIO_TEST_ADS, domyslnie
 * wylaczony w wersji publicznej).
 */
object StartIoRewardedProvider {

    private var initialized = false
    private var consentDone = false
    private const val LOAD_TIMEOUT_MS = 15_000L

    /**
     * Zgoda UMP/RODO + inicjalizacja Start.io (raz na proces). Uzywane przez
     * wszystkie formaty (banner/native/interstitial/rewarded), zeby SDK nie
     * startowal przed zgoda. Odmowa personalizacji = flaga "pas" false.
     */
    fun ensureInit(activity: Activity, onReady: () -> Unit) {
        if (!AdsConfig.startIoActive) return
        if (consentDone && initialized) {
            onReady()
            return
        }
        GoogleRewardedProvider.ensureConsentAndInit(activity) { personalized ->
            consentDone = true
            initIfNeeded(activity, personalized, onReady)
        }
    }

    private fun initIfNeeded(activity: Activity, personalized: Boolean, onReady: () -> Unit) {
        if (initialized) {
            // Zmiana zgody w trakcie zycia aplikacji: wyslij flage ponownie.
            StartAppSDK.setUserConsent(
                activity, "pas", System.currentTimeMillis(), personalized)
            onReady()
            return
        }
        initialized = true
        StartAppAd.disableSplash()
        StartAppAd.disableAutoInterstitial()
        if (AdsConfig.STARTIO_TEST_ADS) StartAppSDK.setTestAdsEnabled(true)
        StartAppSDK.initParams(activity.applicationContext, AdsConfig.STARTIO_APP_ID)
            .setReturnAdsEnabled(false)
            .setCallback {
                StartAppSDK.setUserConsent(
                    activity, "pas", System.currentTimeMillis(), personalized)
                activity.runOnUiThread { onReady() }
            }
            .init()
    }

    /**
     * Pokazuje reklame Start.io. onReward tylko po onVideoCompleted.
     * onUnavailable tylko gdy reklama sie nie zaladowala/nie wyswietlila
     * (mozna probowac nastepne zrodlo). Zamkniecie wyswietlonej reklamy
     * przed koncem nie wola zadnego callbacku (jak w AdMob).
     */
    fun show(activity: Activity, personalized: Boolean,
             onReward: () -> Unit, onUnavailable: () -> Unit) {
        if (!AdsConfig.startIoActive) {
            onUnavailable()
            return
        }
        initIfNeeded(activity, personalized) {
            val gate = RewardGate()
            var settled = false
            fun unavailableOnce() {
                if (!settled && gate.onSourceUnavailable()) {
                    settled = true
                    onUnavailable()
                }
            }
            val ad = StartAppAd(activity)
            ad.setVideoListener(object : VideoListener {
                override fun onVideoCompleted() {
                    if (gate.onVideoCompleted()) {
                        settled = true
                        activity.runOnUiThread { onReward() }
                    }
                }
            })
            val handler = Handler(Looper.getMainLooper())
            val timeout = Runnable { unavailableOnce() }
            handler.postDelayed(timeout, LOAD_TIMEOUT_MS)
            ad.loadAd(StartAppAd.AdMode.REWARDED_VIDEO, object : AdEventListener {
                override fun onReceiveAd(loaded: Ad) {
                    handler.removeCallbacks(timeout)
                    if (settled) return
                    val shown = ad.showAd(object : AdDisplayListener {
                        override fun adDisplayed(a: Ad) {}
                        override fun adClicked(a: Ad) {}
                        override fun adHidden(a: Ad) {
                            if (!gate.rewarded) gate.onClosedWithoutReward()
                            settled = true
                        }
                        override fun adNotDisplayed(a: Ad) = unavailableOnce()
                    })
                    if (!shown) unavailableOnce()
                }

                override fun onFailedToReceiveAd(failed: Ad?) {
                    handler.removeCallbacks(timeout)
                    unavailableOnce()
                }
            })
        }
    }
}

/**
 * Pozostale formaty Start.io (v1.1.1): banner, native, interstitial.
 * Wszystkie po zgodzie UMP, asynchronicznie, bez crasha przy braku reklamy.
 * Splash/return/autostitiale wylaczone w inicjalizacji.
 */
object StartIoAds {

    // --- Banner: jeden egzemplarz, przepinany miedzy Pulpitem a Wiecej ---
    private var banner: Banner? = null
    var bannerLoaded: Boolean = false
        private set

    fun bannerView(activity: Activity, onLoaded: () -> Unit): Banner? {
        if (!AdsConfig.STARTIO_BANNER_ENABLED || !AdsConfig.startIoActive) return null
        banner?.let { return it }
        val b = Banner(activity, object : BannerListener {
            override fun onReceiveAd(view: View) {
                bannerLoaded = true
                activity.runOnUiThread { onLoaded() }
            }
            override fun onFailedToReceiveAd(view: View) { bannerLoaded = false }
            override fun onImpression(view: View) {}
            override fun onClick(view: View) {}
        })
        banner = b
        return b
    }

    // --- Native: preload 3 reklam do listy Rzeczy ---
    private var nativeAds: List<NativeAdDetails> = emptyList()
    private var nativeLoading = false

    fun preloadNative(activity: Activity) {
        if (!AdsConfig.STARTIO_NATIVE_ENABLED || nativeLoading || nativeAds.isNotEmpty()) return
        nativeLoading = true
        val loader = StartAppNativeAd(activity)
        loader.setPreferences(NativeAdPreferences()
            .setAdsNumber(3)
            .setAutoBitmapDownload(true))
        loader.loadAd(object : AdEventListener {
            override fun onReceiveAd(ad: Ad) {
                nativeLoading = false
                nativeAds = loader.getNativeAds() ?: emptyList()
            }
            override fun onFailedToReceiveAd(ad: Ad?) {
                nativeLoading = false
                nativeAds = emptyList()
            }
        })
    }

    /** Gotowa reklama native o danym indeksie albo null (lista krotka/brak). */
    fun nativeAd(index: Int): NativeAdDetails? = nativeAds.getOrNull(index)

    // --- Interstitial: tylko po zakonczonej akcji, twarde limity ---
    private var interstitial: StartAppAd? = null
    private var interstitialReady = false
    private var interstitialLoading = false

    fun preloadInterstitial(activity: Activity) {
        if (!AdsConfig.STARTIO_INTERSTITIAL_ENABLED || interstitialReady ||
            interstitialLoading) return
        interstitialLoading = true
        val ad = StartAppAd(activity)
        interstitial = ad
        ad.loadAd(object : AdEventListener {
            override fun onReceiveAd(loaded: Ad) {
                interstitialLoading = false
                interstitialReady = true
            }
            override fun onFailedToReceiveAd(failed: Ad?) {
                interstitialLoading = false
                interstitialReady = false
            }
        })
    }

    /**
     * Pokazuje interstitial po zakonczonej akcji uzytkownika, jesli limity
     * (maks. 1/5 min, maks. 3/dzien) i gotowosc reklamy na to pozwalaja.
     * Nigdy przy starcie aplikacji ani w trakcie kalkulatora/oceny/wyszukiwania
     * - wywolujace miejsca sa tylko zapis rzeczy i kopiowanie ogloszenia.
     */
    fun maybeShowInterstitial(activity: Activity) {
        if (!AdsConfig.STARTIO_INTERSTITIAL_ENABLED || !interstitialReady) return
        val prefs = activity.getSharedPreferences("zyskflip", Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val state = InterstitialCap.State(
            lastShownMs = prefs.getLong("interstitial_last_ms", 0L),
            dayKey = prefs.getString("interstitial_day", "") ?: "",
            countToday = prefs.getInt("interstitial_count", 0)
        )
        val now = System.currentTimeMillis()
        if (!InterstitialCap.canShow(state, now, today,
                AdsConfig.STARTIO_INTERSTITIAL_ENABLED)) return
        val ad = interstitial ?: return
        interstitialReady = false
        val shown = ad.showAd(object : AdDisplayListener {
            override fun adDisplayed(a: Ad) {
                val recorded = InterstitialCap.recordShown(state, System.currentTimeMillis(), today)
                prefs.edit()
                    .putLong("interstitial_last_ms", recorded.lastShownMs)
                    .putString("interstitial_day", recorded.dayKey)
                    .putInt("interstitial_count", recorded.countToday)
                    .apply()
            }
            override fun adHidden(a: Ad) = preloadInterstitial(activity)
            override fun adClicked(a: Ad) {}
            override fun adNotDisplayed(a: Ad) = preloadInterstitial(activity)
        })
        if (!shown) preloadInterstitial(activity)
    }
}

/**
 * Waterfall reklam z nagroda: najpierw Start.io, przy braku wypelnienia
 * AdMob. Zgoda UMP/RODO zbierana raz przed inicjalizacja obu SDK;
 * odmowa personalizacji respektowana (Start.io: flaga "pas"=false,
 * AdMob: niespersonalizowane wg UMP). Nagroda dokladnie raz, tylko po
 * ukonczeniu reklamy z dowolnego zrodla.
 */
object WaterfallRewardedProvider : AdsConfig.RewardedAdProvider {
    override fun show(activity: Activity, onReward: () -> Unit, onUnavailable: () -> Unit) {
        val order = AdWaterfall.order(AdsConfig.startIoActive, AdsConfig.admobActive)
        if (order.isEmpty()) {
            onUnavailable()
            return
        }
        var rewardGiven = false
        fun rewardOnce() {
            if (!rewardGiven) {
                rewardGiven = true
                onReward()
            }
        }
        fun trySource(index: Int, personalized: Boolean) {
            if (index >= order.size) {
                if (!rewardGiven) onUnavailable()
                return
            }
            when (order[index]) {
                AdWaterfall.Source.STARTIO -> StartIoRewardedProvider.show(
                    activity, personalized, ::rewardOnce) { trySource(index + 1, personalized) }
                AdWaterfall.Source.ADMOB -> GoogleRewardedProvider.show(
                    activity, ::rewardOnce) { trySource(index + 1, personalized) }
            }
        }
        GoogleRewardedProvider.ensureConsentAndInit(activity) { personalized ->
            trySource(0, personalized)
        }
    }
}
