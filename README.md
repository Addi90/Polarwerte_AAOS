# Polarwerte für Android Automotive OS

Polarwerte ist eine native Diagnose-App für den Polestar 2. Sie zeigt Akku-, Lade- und Antriebsdaten im geparkten Fahrzeug. Die App kombiniert verfügbare Signale aus Android Automotive mit Messwerten eines Bluetooth-LE-OBD2-Adapters. Der Demo-Modus funktioniert ohne Fahrzeug und Adapter.

## Demo

Unter **Menü → Verbindung → Demo starten** werden simulierte Messwerte angezeigt.

| Übersicht | Zellspannungen | Akkutemperaturen |
| --- | --- | --- |
| ![Übersicht mit Ladebereitschaft und Leistungsverlauf](docs/screenshots/overview.png) | ![Zellspannungen mit hervorgehobenen Extremwerten und Spreizung](docs/screenshots/battery-voltage.png) | ![Temperaturkarte mit Sensorgruppen und Temperaturspanne](docs/screenshots/battery-temperature.png) |

## Lokal bauen und starten

Der Stand im Repository ist Version **0.7**. Die App ist in Kotlin mit Jetpack Compose geschrieben und benötigt Android Automotive OS ab API 29. Zum Bauen sind JDK 17, Android SDK 35 und Build Tools 35.0.0 erforderlich.

1. Das Repository in Android Studio öffnen. Als Ziel ein Automotive-AVD wählen und **Run** drücken.
2. Alternativ `./gradlew testDebugUnitTest lintDebug assembleDebug` im Repository ausführen. Die Debug-APK liegt unter `app/build/outputs/apk/debug/`.

Auf dem eingerichteten Mac startet `./dev emulator` das Profil `Polarwerte_AAOS`. Mit `./dev install` lässt sich die App auf dem laufenden Emulator installieren und öffnen. `./dev` baut zusätzlich ein Debug-Bundle. Der Robolectric-Test `RenderTest` schreibt die Übersicht nach `app/build/reports/testDebugUnitTest/portrait.png`.

## Prüfen im Fahrzeug

1. **Übersicht** zeigt Ladebereitschaft, Akkuleistung, Leistungslimit und Akkutemperatur. Die Akkuleistung ist der vorzeichenbehaftete Momentanwert des Hochvolt-Akkus. Der Leistungsverlauf in Übersicht und Fahrt zeigt die letzten zwei oder fünf Minuten. Orange steht für Entnahme, Blau für Leistung in den Akku. Messlücken bleiben leer. Der Verlauf wird beim Trennen verworfen und nicht dauerhaft gespeichert. Die Ladebereitschaft entspricht der aktuellen Ladegrenze des Batteriemanagementsystems (BMS). Das Leistungslimit ist die Entladegrenze des BMS. Falls der wärmste Akkusensor nicht verfügbar ist, zeigt die App die Durchschnittstemperatur aus Android Automotive, sofern vorhanden.
2. **Batterie** zeigt Hochvolt-Akku, Laden und 12-V-Batterie. **Batteriekarte** öffnet eine eigene Seite. Bei bestehender OBD2-Verbindung startet dort eine Messung mit bis zu 108 Zellspannungen und 54 Temperatursensoren. Beim Verlassen der Karte endet die Abfrage nach dem laufenden Befehl. In der Karte zwischen **Zellspannung** und **Temperatur** wechseln und eine Messgruppe für Einzelwerte antippen. Jede Gruppe zeigt ihre kleinste und größte gültige Messung im Kopf. Minimum, Maximum und Spreizung beziehen sich auf die gültigen Werte der aktuellen Messung. Die Positionen im Akku sind unbekannt. Die Karte folgt der Diagnosereihenfolge.
3. **Fahrt** zeigt Geschwindigkeit, Fahrstufe, Kilometerstand und Messwerte zum Antrieb.
4. Unter **Menü → Verbindung** nur im Stand nach dem eigenen BLE-ELM327 suchen. Andere OBD-Apps vorher trennen. Android 10 und 11 verlangen dafür eine Standortfreigabe. Die App liest keinen Standort und sendet zum Fahrzeug ausschließlich UDS-22-Lesebefehle. Die Verbindung bleibt beim Seitenwechsel bestehen und endet beim Verlassen der App oder beim Trennen. Über **Fahrzeugzugriff anfragen** lassen sich die Freigaben für Android Automotive anfragen. **Demo starten** zeigt simulierte Werte.
5. Über **Menü → Diagnose** lassen sich die einzelnen Signale prüfen. **Menü → Export** speichert eine Momentaufnahme der zwölf ausgewählten Android-Automotive-Signale als JSON oder CSV lokal in Downloads. Die App bleibt im Dunkelmodus und enthält keine Netzwerkberechtigung.

Die APK unter app/build/outputs/apk/debug ist für Entwicklung und Tests signiert. Die AAB-Datei unter app/build/outputs/bundle/debug ist kein veröffentlichungsfertiger Release. Installation auf dem Polestar und Zugriff auf reale Signale bleiben zu prüfen.

## Weitere Dokumentation

- [Interner Google-Play-Test und signierte Builds](PLAY.md)
- [Prüfplan für den Polestar 2](docs/vehicle-validation.md)
- [Polarwerte für iPhone, iPad und Mac](https://github.com/Addi90/Polarwerte)
