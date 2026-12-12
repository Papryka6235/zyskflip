# Reklamy AdMob w ZyskFlip — plan v1.1 (reklamy z nagrodą)

Model: **klasyczne dane za darmo, rozbudowane dane po reklamie z nagrodą
na 24 godziny.** Bez banerów i bez wyskakujących interstitiali — reklama tylko
po świadomym tapnięciu przycisku „Obejrzyj reklamę i odblokuj na 24 godziny”,
nagroda opisana przed reklamą i przyznawana po obejrzeniu do końca.

Stan na 12.12.2026: konto AdMob założone, aplikacja ZyskFlip i jednostka
Rewarded „Rozbudowane_dane_24h” utworzone, prawdziwe ID wbudowane w v1.0
(App ID ca-app-pub-2505848182864218~1155682765, jednostka
ca-app-pub-2505848182864218/9525127374). Wcześniejsze duplikaty jednostek
(.../7515855792 i .../7045082502) warto zarchiwizować w panelu AdMob
(Jednostki reklamowe → ⋮ → Archiwizuj), żeby nie było zamieszania
w statystykach — aplikacja ich nie używa.
Nowa jednostka może zacząć pokazywać reklamy po ok. godzinie, a aplikacja
spoza sklepu może wymagać weryfikacji app-ads.txt i przeglądu gotowości,
więc pierwsze reklamy mogą być ograniczone.

## Krok 1. Dodaj aplikację w AdMob

1. Wejdź na https://admob.google.com i zaloguj się.
2. **Aplikacje → Dodaj aplikację**.
3. Platforma: **Android**. „Czy aplikacja jest opublikowana w sklepie?” → **Nie**
   (ZyskFlip jest dystrybuowany przez GitHub, nie Google Play).
4. Nazwa aplikacji: **ZyskFlip**. Kliknij **Dodaj**.
5. AdMob pokaże **App ID** w formacie `ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY`.
   Skopiuj go i wyślij Muse (to ID publiczne, trafia do APK).

## Krok 2. Utwórz jednostkę reklamową Rewarded

1. W AdMob otwórz aplikację **ZyskFlip → Jednostki reklamowe → Dodaj jednostkę**.
2. Format: **Z nagrodą (Rewarded)**.
3. Nazwa jednostki: `rozbudowane_dane_24h`.
4. Nagroda: nazwa np. `rozbudowane_dane_24h`, ilość `1` (informacyjne —
   aplikacja sama przyznaje 24 godziny po obejrzeniu).
5. Zapisz. AdMob pokaże **ID jednostki** w formacie
   `ca-app-pub-XXXXXXXXXXXXXXXX/ZZZZZZZZZZ`. Wyślij je Muse.

## Krok 3. Weryfikacja app-ads.txt (ważne!)

Od stycznia 2025 nowe aplikacje AdMob wymagają weryfikacji pliku
`app-ads.txt` na stronie dewelopera. Aplikacje spoza sklepów mogą mieć
**ograniczone serwowanie reklam** do czasu weryfikacji i przeglądu
gotowości aplikacji przez Google — reklamy mogą więc na początku
nie wypełniać się w 100% i to nie musi być błąd aplikacji.

Plik `app-ads.txt` z właściwą linią jest dołączony do pakietu:
`google.com, pub-2505848182864218, DIRECT, f08c47fec0942fa0`

1. Utwórz na GitHubie repozytorium o nazwie dokładnie
   **Papryka6235.github.io** (publiczne) — to strona główna Twojego konta.
2. Wgraj do niego plik `app-ads.txt` w głównym katalogu (root).
   GitHub Pages dla repozytorium `*.github.io` działa automatycznie
   z gałęzi main.
3. Sprawdź w przeglądarce: https://papryka6235.github.io/app-ads.txt
   — ma pokazać jedną linię jak wyżej.
4. W AdMob: **Aplikacje → ZyskFlip → Ustawienia aplikacji** — podaj adres
   strony dewelopera `https://papryka6235.github.io/` (jeśli panel o to pyta).
5. W AdMob otwórz weryfikację app-ads.txt i poczekaj na status
   „Zweryfikowano” (może potrwać do 24 h).

## Krok 4. Integracja w aplikacji (zrobione w v1.0)

1. ID wpisane w jedno miejsce: `AdsConfig.kt` (`ADMOB_APP_ID`,
   `REWARDED_UNIT_ID`, `ENABLED = true`).
2. Dołączenie Google Mobile Ads SDK + UMP (zgoda RODO dla EOG):
   gotowy kod czeka w `app/src/ads/java/.../GoogleRewardedProvider.kt`.
3. Manifest: uprawnienia INTERNET, ACCESS_NETWORK_STATE, AD_ID oraz
   meta-data `com.google.android.gms.ads.APPLICATION_ID`.
4. Przepływ: tapnięcie → formularz zgody UMP (gdy wymagany) → reklama →
   nagroda 24 godziny tylko po obejrzeniu do końca (`onUserEarnedReward`);
   brak reklamy/offline = komunikat, bez kary i bez nagrody.
5. Aktualizacja polityki prywatności (reklamy, identyfikator reklamowy, UMP)
   **przed** wydaniem wersji z reklamami.
6. Testy wyłącznie na urządzeniu testowym / testowej jednostce Google.
   **Nigdy nie klikaj własnych prawdziwych reklam** i nie proś o to innych —
   to najszybsza droga do blokady konta AdMob. Testowe ID Google nigdy
   nie trafiają do publicznego APK.

## Krok 5. Wypłaty

- Próg wypłaty w PLN: **300 zł** (wg pomocy Google AdMob). Poniżej tej kwoty
  saldo przechodzi na kolejny miesiąc.
- Przed pierwszą wypłatą AdMob poprosi o: weryfikację tożsamości i adresu
  (PIN pocztą na adres z konta), dane podatkowe oraz konto bankowe.
  Uzupełnij je od razu po założeniu konta, żeby nie blokowały wypłaty.
- Wypłaty zwykle ok. 21. dnia miesiąca za poprzedni miesiąc, jeśli saldo
  przekroczyło próg.

## Uczciwa ekonomia (szacunki, nie obietnice)

Stawki za reklamy z nagrodą w Polsce są zmienne. Przyjmijmy **szacunkowo**
eCPM rewarded 20–50 zł (czyli 20–50 zł za 1000 obejrzanych reklam;
realnie zależy od sezonu, użytkowników i wypełnienia, a aplikacja spoza
sklepu może mieć ograniczone serwowanie do czasu weryfikacji app-ads.txt).

| Założenie (szacunek) | Reklam na 300 zł |
|---|---|
| eCPM 20 zł (0,02 zł / reklamę) | 15 000 |
| eCPM 35 zł (0,035 zł / reklamę) | ok. 8 600 |
| eCPM 50 zł (0,05 zł / reklamę) | 6 000 |

\* Przy odblokowaniu na 24 godziny aktywny użytkownik ogląda reklamę
mniej więcej raz dziennie w dni, gdy korzysta z rozbudowanych danych.
Zakładając ok. 10 obejrzeń miesięcznie na aktywnego użytkownika
(korzystanie co 2–3 dni), do 300 zł potrzeba orientacyjnie:
ok. 1 500 użytkowników przy eCPM 20 zł, ok. 860 przy 35 zł,
ok. 600 przy 50 zł. Przy codziennym korzystaniu (ok. 25 reklam
miesięcznie) liczby spadają do ok. 600 / 345 / 240 użytkowników.
Krótsze odblokowanie = więcej reklam, ale też większe ryzyko,
że część użytkowników zrezygnuje z rozbudowanych danych.

Wnioski bez lukru:

- Sam GitHub daje mały zasięg — o zarobku zdecyduje promocja
  (grupy sprzedawców Vinted z poszanowaniem regulaminów grup,
  Shortsy/TikToki z konkretnymi przykładami zysku, polecenia).
- Pierwsze 300 zł to cel na setki–tysiące aktywnych użytkowników,
  nie na kilkanaście pobrań. Traktuj v1.0 jako budowanie bazy użytkowników,
  a reklamy jako dodatek, który rośnie razem z nią.
- Model rewarded jest uczciwy i dobrze przyjmowany, ale zarabia tylko,
  gdy rozbudowane dane są naprawdę przydatne — warto je rozwijać
  (np. historia cen własnych rzeczy, raport miesięczny PDF).
