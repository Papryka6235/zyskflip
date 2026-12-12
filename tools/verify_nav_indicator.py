#!/usr/bin/env python3
"""Weryfikacja geometrii wskaznika dolnej nawigacji ZyskFlip.

Modeluje uklad z MainActivity.buildNavPill/positionNavIndicator:
- pigulka ma marginesy boczne 16 dp, wiersz kolumn padding 8 dp z kazdej strony,
- 5 kolumn o rownej wadze; srodek kolumny i = 8dp + slot*(i+0.5),
- wskaznik: leftMargin 8 dp, szerokosc round(slot), translationX = slot*tab
  (po poprawce v1.2.1; wczesniej translationX = 8dp + slot*tab, czyli
  podwojne doliczenie marginesu i przesuniecie o 8 dp w prawo).
Sprawdza dla kilku szerokosci ekranu i gestosci, ze srodek wypelnienia
pokrywa sie ze srodkiem kolumny ikony+etykiety dla kazdej zakladki.
"""
import sys

LABELS = ["Pulpit", "Kalkulator", "Rzeczy", "Ogłoszenie", "Więcej"]


def dp(v, density):
    return int(v * density)  # jak dp() w MainActivity: (v * density).toInt()


def check(screen_dp, density):
    pill = dp(screen_dp - 32, density)  # marginesy 16 dp z kazdej strony
    slot = (pill - dp(16, density)) / len(LABELS)
    width = round(slot)
    rows = []
    for tab in range(len(LABELS)):
        col_center = dp(8, density) + slot * (tab + 0.5)
        new_center = dp(8, density) + slot * tab + width / 2
        old_center = dp(8, density) + (dp(8, density) + slot * tab) + width / 2
        rows.append((tab, abs(new_center - col_center) / density,
                     abs(old_center - col_center) / density))
    return rows


def main():
    worst_new = 0.0
    worst_old = 0.0
    for screen_dp in (320, 360, 384, 393, 411, 430, 480, 600):
        for density in (2.0, 2.625, 3.0, 3.5):
            for tab, err_new, err_old in check(screen_dp, density):
                worst_new = max(worst_new, err_new)
                worst_old = max(worst_old, err_old)
                status = "OK" if err_new < 0.5 else "FAIL"
                print(f"ekran {screen_dp}dp dens {density} {LABELS[tab]:<11} "
                      f"blad nowy {err_new:.3f}dp (stary {err_old:.2f}dp) {status}")
    print(f"\nNajwiekszy blad po poprawce: {worst_new:.3f} dp; "
          f"przed poprawka: {worst_old:.2f} dp")
    if worst_new >= 0.5:
        print("FAIL: wskaznik nie jest wysrodkowany")
        return 1
    print("OK: srodek wypelnienia = srodek kolumny dla wszystkich zakladek")
    return 0


if __name__ == "__main__":
    sys.exit(main())
