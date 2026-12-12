# Reklamy Start.io w ZyskFlip (v1.1.1)

## Dlaczego Start.io

AdMob nie serwuje reklam do niezweryfikowanej aplikacji spoza Google Play
(potwierdzone na telefonie: „Reklama chwilowo niedostępna”). Start.io działa
w APK dystrybuowanym z GitHuba, więc od v1.1.1 jest **głównym źródłem**
reklam z nagrodą, a AdMob zostaje jako **zapasowe** (waterfall:
Start.io → AdMob). Po publikacji w Play i weryfikacji app-ads.txt kolejność
można odwrócić w `AdsConfig`/`AdWaterfall`.

## Konfiguracja

- SDK: `com.startapp:inapp-sdk:5.5.2` (Maven Central)
- App ID: `211603624` (konto Antoniego) — w `AdsConfig.STARTIO_APP_ID`
  i meta-data `com.startapp.sdk.APPLICATION_ID` w manifeście
- Rewarded video (`AdMode.REWARDED_VIDEO`), tylko po tapnięciu
  użytkownika; nagroda (24 h) wyłącznie w `onVideoCompleted`, dokładnie raz
- Banner 320×50 na dole Pulpitu i zakładki Więcej (nad nawigacją),
  z zarezerwowanym miejscem w layoucie i etykietą REKLAMA; ukryty,
  dopóki reklama się nie załaduje
- Native Ads w liście Rzeczy co 4 pozycje (tylko gdy lista ma min. 5
  pozycji i reklama jest załadowana), karta oznaczona REKLAMA w stylu apki
- Interstitial tylko po zakończonej akcji (zapis rzeczy, skopiowanie
  ogłoszenia), maks. 1 na 5 minut i maks. 3 dziennie (`InterstitialCap`,
  stan w preferencjach); nigdy przy starcie, w kalkulatorze, ocenie oferty
  ani wyszukiwaniu. Każdy format można wyłączyć flagą w `AdsConfig`
  (`STARTIO_BANNER_ENABLED` / `STARTIO_NATIVE_ENABLED` /
  `STARTIO_INTERSTITIAL_ENABLED`)
- Splash i return ads wyłączone: meta-data `SPLASH_ENABLED=false`,
  `RETURN_ADS_ENABLED=false`, `StartAppAd.disableSplash()`,
  `setReturnAdsEnabled(false)`, `disableAutoInterstitial()`
- Auto-init provider usunięty z manifestu — SDK inicjalizowane w kodzie
  dopiero po zgodzie UMP/RODO; wybór użytkownika przekazywany flagą
  `setUserConsent(..., "pas", ..., personalized)` (odmowa = reklamy
  niespersonalizowane)
- Tryb testowy: `AdsConfig.STARTIO_TEST_ADS = false` w wersji publicznej.
  Do testów deweloperskich ustaw `true` lokalnie i **nie publikuj** takiego
  APK. Nie klikaj własnych prawdziwych reklam ani nie oglądaj ich dla
  nagrody — grozi to blokadą konta za nieprawidłowy ruch.

## app-ads.txt — DO UZUPEŁNIENIA

Linia Start.io wymaga **seller/account ID** z panelu Start.io
(format: `start.io, SELLER_ID, DIRECT`). App ID `211603624` to **nie**
seller ID, więc w `app-ads.txt` jest zakomentowany placeholder.
Po ustaleniu seller ID w panelu Start.io odkomentuj linię, wpisz ID
i opublikuj plik w root domeny dewelopera podanej w listingu sklepu.

## Prywatność / Data Safety

Wg dokumentacji Start.io SDK zbiera i udostępnia w celach reklamowych:
adres IP i przybliżoną lokalizację (dokładna tylko przy uprawnieniu
lokalizacji, którego ZyskFlip nie ma), identyfikator reklamowy Androida
(przy nim dane o zainstalowanych aplikacjach) oraz dane diagnostyczne SDK.
Polityka prywatności i deklaracje Play w pakietach są o to uzupełnione.
