package pl.antoni.zyskflip

import android.app.Activity

/**
 * Reklamy z nagroda (rewarded) - jedyny format reklam w ZyskFlip.
 * Bez banerow, interstitiali, splash i return ads: reklama tylko po
 * swiadomym tapnieciu uzytkownika, nagroda (rozbudowane dane na 24 godziny)
 * opisana przed reklama i przyznawana tylko po obejrzeniu do konca.
 *
 * Zrodla (waterfall, v1.1.1):
 * 1. Start.io (SDK 5.5.2) - glowne zrodlo w APK z GitHuba, bo AdMob nie
 *    serwuje reklam do niezweryfikowanej aplikacji spoza Google Play.
 * 2. Google AdMob (Mobile Ads SDK 25.5.0) - zapasowe, po publikacji w Play
 *    i weryfikacji app-ads.txt moze przejac role glownego.
 * Zgoda UMP/RODO 4.0.0 przed inicjalizacja obu SDK; odmowa personalizacji
 * respektowana w obu sieciach.
 *
 * ID sa publiczne (trafiaja do APK). App ID AdMob i Start.io sa tez
 * w AndroidManifest.xml (meta-data) - przy zmianie zaktualizuj oba miejsca.
 * NIGDY nie wlaczaj trybu testowego ani testowych ID w wersji publicznej.
 * Szczegoly: REKLAMY-ADMOB.md i REKLAMY-STARTIO.md w pakiecie GitHub.
 */
object AdsConfig {
    const val ENABLED = true

    // Start.io (konto Antoniego, aplikacja ZyskFlip)
    const val STARTIO_APP_ID = "211603624"
    /** Tryb testowy Start.io - TYLKO do testow deweloperskich, nigdy w release. */
    const val STARTIO_TEST_ADS = false

    // v1.3: TYLKO rewarded pelnoekranowa. Banner, native i interstitial
    // wylaczone flagami, a ich sloty/wywolania usuniete z UI (bez pustych
    // miejsc i etykiet REKLAMA). Nie wlaczac bez decyzji Antoniego.
    const val STARTIO_BANNER_ENABLED = false
    const val STARTIO_NATIVE_ENABLED = false
    const val STARTIO_INTERSTITIAL_ENABLED = false

    // Google AdMob
    const val ADMOB_APP_ID = "ca-app-pub-2505848182864218~1155682765"
    const val REWARDED_UNIT_ID = "ca-app-pub-2505848182864218/9525127374" // Rozbudowane_dane_24h

    val startIoActive: Boolean
        get() = ENABLED && STARTIO_APP_ID.isNotBlank()
    val admobActive: Boolean
        get() = ENABLED && ADMOB_APP_ID.isNotBlank() && REWARDED_UNIT_ID.isNotBlank()
    val adsActive: Boolean
        get() = startIoActive || admobActive

    /** Abstrakcja dostawcy reklamy z nagroda. */
    interface RewardedAdProvider {
        /**
         * Pokazuje reklame. onReward wolane TYLKO po obejrzeniu do konca
         * (onVideoCompleted / onUserEarnedReward), dokladnie raz.
         * onUnavailable - gdy zadne zrodlo nie ma reklamy (brak sieci,
         * brak wypelnienia) - bez kary i bez nagrody za nieobejrzana reklame.
         */
        fun show(activity: Activity, onReward: () -> Unit, onUnavailable: () -> Unit)
    }

    val provider: RewardedAdProvider = WaterfallRewardedProvider
}
