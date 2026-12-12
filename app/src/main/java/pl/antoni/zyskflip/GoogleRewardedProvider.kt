package pl.antoni.zyskflip

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentForm
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform

/**
 * Prawdziwy dostawca reklam z nagroda (Google Mobile Ads SDK 25.5.0 + UMP 4.0.0).
 * Jednostka: Rozbudowane_dane_24h (ID w AdsConfig).
 *
 * Zasady: reklama tylko po tapnieciu uzytkownika, nagroda wylacznie
 * w onUserEarnedReward (po obejrzeniu do konca), brak reklamy/offline
 * = komunikat bez kary i bez nagrody za nieobejrzana reklame.
 * NIGDY nie klikaj wlasnych prawdziwych reklam; testuj na urzadzeniu testowym.
 */
object GoogleRewardedProvider : AdsConfig.RewardedAdProvider {

    private var initialized = false
    private var rewardedAd: RewardedAd? = null
    private var loading = false

    /**
     * Zgoda UMP/RODO (EOG) + inicjalizacja SDK AdMob. onReady dostaje
     * informacje, czy uzytkownik zgodzil sie na personalizacje reklam
     * (cele TCF 1/3/4); waterfall przekazuje ja Start.io jako flage "pas".
     * Odmowa = reklamy niespersonalizowane w obu sieciach.
     */
    fun ensureConsentAndInit(activity: Activity, onReady: (personalized: Boolean) -> Unit) {
        val params = ConsentRequestParameters.Builder().build()
        val consentInfo: ConsentInformation =
            UserMessagingPlatform.getConsentInformation(activity)
        fun done() {
            initSdk(activity)
            val notRequired = consentInfo.consentStatus ==
                ConsentInformation.ConsentStatus.NOT_REQUIRED
            val purposes = activity
                .getSharedPreferences(activity.packageName + "_preferences", Context.MODE_PRIVATE)
                .getString("IABTCF_PurposeConsents", null)
            onReady(AdConsent.personalizedFromTcf(purposes, notRequired))
        }
        consentInfo.requestConsentInfoUpdate(
            activity, params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                    // Blad formularza zgody nie blokuje aplikacji; SDK sam
                    // ograniczy personalizacje zgodnie ze statusem zgody.
                    done()
                }
            },
            { done() }
        )
    }

    private fun initSdk(context: Context) {
        if (!initialized) {
            initialized = true
            MobileAds.initialize(context.applicationContext) {}
        }
    }

    private fun preload(activity: Activity) {
        if (rewardedAd != null || loading || !AdsConfig.admobActive) return
        loading = true
        RewardedAd.load(
            activity,
            AdsConfig.REWARDED_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    loading = false
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    loading = false
                }
            }
        )
    }

    /** Czy formularz opcji prywatnosci UMP jest wymagany (EOG). */
    fun isPrivacyOptionsRequired(activity: Activity): Boolean =
        UserMessagingPlatform.getConsentInformation(activity)
            .privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) {}
    }

    override fun show(activity: Activity, onReward: () -> Unit, onUnavailable: () -> Unit) {
        if (!AdsConfig.admobActive) {
            onUnavailable()
            return
        }
        ensureConsentAndInit(activity) {
            val ad = rewardedAd
            if (ad == null) {
                // Laduj i pokaz od razu po zaladowaniu (pierwsze tapniecie).
                if (loading) {
                    onUnavailable()
                    return@ensureConsentAndInit
                }
                loading = true
                RewardedAd.load(
                    activity,
                    AdsConfig.REWARDED_UNIT_ID,
                    AdRequest.Builder().build(),
                    object : RewardedAdLoadCallback() {
                        override fun onAdLoaded(loaded: RewardedAd) {
                            rewardedAd = loaded
                            loading = false
                            showLoaded(activity, loaded, onReward, onUnavailable)
                        }
                        override fun onAdFailedToLoad(error: LoadAdError) {
                            rewardedAd = null
                            loading = false
                            onUnavailable()
                        }
                    }
                )
                return@ensureConsentAndInit
            }
            showLoaded(activity, ad, onReward, onUnavailable)
        }
    }

    private fun showLoaded(
        activity: Activity, ad: RewardedAd,
        onReward: () -> Unit, onUnavailable: () -> Unit
    ) {
        run {
            var rewardEarned = false
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    rewardedAd = null
                    preload(activity)
                    if (rewardEarned) onReward()
                    // Zamkniecie przed koncem = brak nagrody, bez kary.
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    rewardedAd = null
                    preload(activity)
                    onUnavailable()
                }
            }
            ad.show(activity) {
                // onUserEarnedReward: obejrzane do konca.
                rewardEarned = true
            }
        }
    }
}
