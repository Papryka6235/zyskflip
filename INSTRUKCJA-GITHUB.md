# Instrukcja: publikacja ZyskFlip na GitHubie (klik po kliku)

Całość zajmie ok. 15 minut. Nic nie kosztuje.

## Krok 1. Utwórz puste repozytorium „zyskflip”

1. Wejdź na: https://github.com/new?name=zyskflip&visibility=public
   (zaloguj się na konto **Papryka6235**, jeśli GitHub o to poprosi).
2. Nazwa powinna być już wpisana: `zyskflip`, widoczność: **Public**.
3. **NIE zaznaczaj** „Add a README file”, „Add .gitignore” ani licencji —
   repozytorium ma być puste.
4. Kliknij zielony przycisk **Create repository**.

## Krok 2. Daj Muse dostęp do repozytorium (zalecane)

Dzięki temu Muse wgra wszystkie pliki za Ciebie.

1. Wejdź na https://github.com/settings/installations
2. Przy aplikacji **Muse** kliknij **Configure**.
3. W sekcji „Repository access” wybierz **Only select repositories**
   i z listy wybierz **Papryka6235/zyskflip** (albo „All repositories”,
   jeśli tak wolisz).
4. Kliknij **Save**.
5. Napisz do Muse: „repo zyskflip gotowe” — Muse wgra pliki z pakietu
   i potwierdzi, co się udało.

> Uwaga: aplikacja Muse nie może sama utworzyć repozytorium na Twoim koncie
> (GitHub zwraca błąd 403) — dlatego krok 1 robisz ręcznie. Wgrywanie plików
> do istniejącego repozytorium działa normalnie.

### Alternatywa: ręczne wgranie plików przez stronę

1. Otwórz https://github.com/Papryka6235/zyskflip
2. Kliknij **uploading an existing file** (albo **Add file → Upload files**).
3. Przeciągnij pliki z folderu `github-package` (bez folderu `build-manual`
   — jego w pakiecie nie ma; keystore nigdy nie trafia na GitHuba!).
4. Na dole kliknij **Commit changes**.
   Uwaga: przeciąganie folderów działa w przeglądarce na komputerze;
   na telefonie wygodniejsza jest droga przez Muse (krok 2).

## Krok 3. Utwórz Release v1.0 z plikiem APK

1. Otwórz https://github.com/Papryka6235/zyskflip/releases
2. Kliknij **Draft a new release** (przy pierwszym razie: **Create a new release**).
3. W polu **Choose a tag** wpisz `v1.0` i kliknij **Create new tag: v1.0 on publish**.
4. **Release title:** `ZyskFlip v1.0`
5. **Describe this release:** wklej treść pliku `RELEASE-v1.0.md` z pakietu.
6. W sekcji **Attach binaries** przeciągnij pliki:
   - `zyskflip.apk`
   - `zyskflip.apk.sha256`
7. Kliknij **Publish release**.

Od teraz ludzie pobierają aplikację z zakładki **Releases** —
link do udostępniania: https://github.com/Papryka6235/zyskflip/releases/latest

## Krok 4. Polityka prywatności na GitHub Pages (potrzebna pod AdMob)

1. Otwórz https://github.com/Papryka6235/zyskflip/settings/pages
2. W **Build and deployment → Source** wybierz **Deploy from a branch**.
3. **Branch:** `main`, folder: `/ (root)`. Kliknij **Save**.
4. Po 1–2 minutach polityka będzie pod adresem:
   https://papryka6235.github.io/zyskflip/polityka-prywatnosci.html
5. Ten adres podasz w AdMob jako stronę dewelopera / politykę prywatności
   (przyda się też do pliku `app-ads.txt` — patrz REKLAMY-ADMOB.md).

## Krok 5. Sprawdź jak użytkownik

1. Na telefonie otwórz link do Releases i pobierz `zyskflip.apk`.
2. Zainstaluj (zezwól na instalację z przeglądarki; przy Play Protect:
   „Więcej szczegółów” → „Zainstaluj mimo to”).
3. Przejdź przez aplikację: Pulpit → przykładowe dane → Kalkulator →
   odblokuj rozbudowane dane → Rzeczy → Generator.

## Wariant „tylko APK” (zamknięty kod)

Jeśli nie chcesz publikować kodu źródłowego, wgraj do repozytorium tylko:
`README.md`, `LICENSE` (opcjonalnie), `header-1280x640.png`, folder
`screenshots/`, `polityka-prywatnosci.html` oraz Release z APK.
Aplikacja będzie działać tak samo; tracisz tylko zalety otwartego kodu
(zaufanie użytkowników, zgłoszenia błędów w Issues, workflow budowania).
Licencja MIT w pakiecie to propozycja — decyzja należy do Ciebie.

## Bezpieczeństwo

- **Nigdy** nie wgrywaj na GitHuba pliku keystore ani hasła do niego
  (są tylko lokalnie w `build-manual/`). Bez klucza nie wydasz aktualizacji,
  która zainstaluje się na obecną wersję — zrób kopię zapasową keystore'a
  i hasła (pendrive / menedżer haseł).
- ID AdMob (App ID i ID jednostki) są publiczne i mogą trafić do kodu/APK.
