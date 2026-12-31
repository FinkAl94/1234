# Workout-Timer (Entwurf)

Offline-fähige Einzeldatei-App (`index.html`) für eigene Workouts – optimiert fürs Smartphone.

## Modi
- **Tabata / EMOM** – Belastung, Pause, Runden und optionale Rundenpause frei einstellbar (Standard 50 s / 10 s). Anzeige: aktuelle und nächste Übung, Countdown, Gesamtrestzeit.
- **AMRAP** – Zeitlimit läuft rückwärts, großer Button „Runde fertig“. Am Ende: Runden, Rundenzeiten, Ø, schnellste/langsamste Runde.
- **For Time** – Stoppuhr, großer Button je Runde, stoppt automatisch nach der eingestellten Rundenzahl. Optionales Zeitlimit (Time Cap). Am Ende: Gesamtzeit, Rundenzeiten, Ø.
- **Angefangene Runde** – bei AMRAP sowie bei For Time mit erreichtem Zeitlimit oder Abbruch trägst du am Ende die zusätzlichen Wiederholungen ein (z. B. „5 Runden + 12 Wdh.“).

## Funktionen
- Workouts mit Übungsreihenfolge (+ optionaler Info wie „15 Wdh.“) speichern, bearbeiten, duplizieren
- Letzte Einstellungen werden pro Workout gemerkt
- Töne (3-2-1), optionale Sprachansage, Vibration, Bildschirm bleibt an
- Verlauf aller Trainings, Export/Import als JSON-Datei
- Android: automatische Sicherung in eine selbst gewählte Datei (*Einstellungen → Datensicherung*). Neues Handy: App öffnen, „Aus Sicherungsdatei wiederherstellen“ wählen, danach sichert sie dort weiter
- Darstellung: Automatisch / Hell / Dunkel (Einstellungen)
- Farben: Lila `#4F2683`, Gold `#FFC62F`, Weiß; Gold steht für „antippen“, in der Pause wird der Bildschirm gold
- Fortschritt und Ergebnis zählen nur wirklich trainierte Intervalle, übersprungene stehen getrennt
- Am Rechner: Leertaste = Pause/Weiter bzw. „Runde fertig“

## Nutzung (offline am Handy)
1. Einmalig auf GitHub: *Settings → Pages → Build and deployment → Source: Deploy from a branch*, Branch `main`, Ordner `/ (root)`, *Save*.
2. Nach 1–2 Minuten ist die App unter `https://<benutzername>.github.io/1234/` erreichbar.
3. Am Handy öffnen und zum Home-Bildschirm hinzufügen (Android: Chrome → Menü ⋮ → „App installieren“ bzw. „Zum Startbildschirm hinzufügen“).
4. Ab dann läuft die App komplett ohne Internet. Updates werden beim nächsten Öffnen mit Netz im Hintergrund geladen.

Daten liegen nur auf dem jeweiligen Gerät – zur Sicherung „Einstellungen → Exportieren“.
Hinweis: Bei Änderungen an den Dateien in `sw.js` die `VERSION` erhöhen.

## Android-App (APK)
Bei jeder Änderung baut GitHub Actions automatisch eine installierbare Android-App (Ordner `android/`, Workflow `.github/workflows/android.yml`).

Installieren:
1. Am Handy öffnen: `https://github.com/FinkAl94/1234/releases/latest/download/workout-timer.apk`
2. Datei öffnen → „Installation aus dieser Quelle zulassen“ bestätigen → Installieren.

Die App läuft komplett offline. Vibration und Sprachansage laufen über Android, der Bildschirm bleibt beim Training an, die Zurück-Taste führt durch die App, Sicherungen werden über den Android-Dateidialog gespeichert.

Signierschlüssel: Damit sich Updates über die alte Version installieren lassen, braucht jede APK denselben Schlüssel. Er liegt nicht im Repository, sondern als GitHub-Secret (*Settings → Secrets and variables → Actions*): `ANDROID_KEYSTORE_BASE64` (Schlüsseldatei, Base64-kodiert) und `ANDROID_KEYSTORE_PASSWORD`. Ohne diese Secrets wird jede APK mit einem neuen Schlüssel signiert – dann vor einem Update Workouts exportieren, alte App deinstallieren, neue installieren, Workouts importieren.
