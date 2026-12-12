package pl.antoni.zyskflip

import android.app.Activity

/**
 * Reklamy z nagroda (rewarded) - jedyny format reklam w ZyskFlip.
 * Bez banerow i bez interstitiali: reklama tylko po swiadomym tapnieciu
 * uzytkownika, nagroda (rozbudowane dane na 24 godziny) opisana przed reklama
 * i przyznawana tylko po obejrzeniu do konca (onUserEarnedReward).
 *
 * v1.0: prawdziwe reklamy Google Mobile Ads SDK 25.5.0 + UMP 4.0.0
 * (zgoda RODO dla EOG przed inicjalizacja reklam).
 * App ID jest tez w AndroidManifest.xml (meta-data APPLICATION_ID) -
 * przy zmianie ID zaktualizuj oba miejsca. ID sa publiczne (trafiaja do APK).
 * NIGDY nie wpisuj tu testowych ID Google w wersji publicznej.
 * Szczegoly: REKLAMY-ADMOB.md w pakiecie GitHub.
 */
object AdsConfig {
    const val ENABLED = true

    const val ADMOB_APP_ID = "ca-app-pub-2505848182864218~1155682765"
    const val REWARDED_UNIT_ID = "ca-app-pub-2505848182864218/9525127374" // Rozbudowane_dane_24h

    val adsActive: Boolean
        get() = ENABLED && ADMOB_APP_ID.isNotBlank() && REWARDED_UNIT_ID.isNotBlank()

    /** Abstrakcja dostawcy reklamy z nagroda. */
    interface RewardedAdProvider {
        /**
         * Pokazuje reklame. onReward wolane TYLKO po obejrzeniu do konca
         * (odpowiednik onUserEarnedReward). onUnavailable - gdy reklama
         * niedostepna (brak sieci, brak wypelnienia, odmowa zgody) -
         * bez kary dla uzytkownika i bez nagrody za nieobejrzana reklame.
         */
        fun show(activity: Activity, onReward: () -> Unit, onUnavailable: () -> Unit)
    }

    val provider: RewardedAdProvider = GoogleRewardedProvider
}
