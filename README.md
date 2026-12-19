# Polarwerte für Android Automotive OS

Polarwerte ist eine native Diagnose-App für den Polestar 2. Sie zeigt Akku-, Lade- und Antriebsdaten im geparkten Fahrzeug. Die App kombiniert verfügbare Signale aus Android Automotive mit Messwerten eines Bluetooth-LE-OBD2-Adapters. Der Demo-Modus funktioniert ohne Fahrzeug und Adapter.

## Demo

Unter **Übersicht → Alle Werte → Menü → Verbindung → Demo starten** werden simulierte Messwerte angezeigt.

| Übersicht | Zellspannungen | Akkutemperaturen |
| --- | --- | --- |
| ![Übersicht mit Ladebereitschaft und Leistungsverlauf](docs/screenshots/overview.png) | ![Zellspannungen mit hervorgehobenen Extremwerten und Spreizung](docs/screenshots/battery-voltage.png) | ![Temperaturkarte mit Sensorgruppen und Temperaturspanne](docs/screenshots/battery-temperature.png) |

## Energie in 0.12

Im Stand unter **Alle Werte → Energie** stehen zwei Ansichten zur Verfügung. Die Demo zeigt hier ein separates Winterbeispiel. In der Fahransicht ergänzt die aktuelle HV-Heizleistung die Akkuleistung. Bei Hinweisen auf Akkuerwärmung erscheint ein Hinweis am Ladelimit auf kompatiblen Listen-Hosts.

- **Vorkonditionierung** zeigt die HV-Heizung, die mittlere Akkutemperatur, den Verlauf des BMS-Ladelimits und den Kühlkreislauf. Die App vermutet eine Akkuerwärmung bei mindestens 0,5 kW Heizleistung über mindestens eine Minute, laufender Pumpe und einem um mindestens 1 °C erwärmten Vorlauf oberhalb der Auslasstemperatur. Das ist eine Heuristik. Eine gezielte Vorbereitung auf einen Ladestopp ist damit nicht nachweisbar.
- **Energiedetektiv** zieht die Heizleistung von der Nettoentnahme ab, wenn das Kabel getrennt ist, beide Werte höchstens drei Sekunden auseinanderliegen und die Differenz nicht negativ ist. Die Heizenergie wird aus aufeinanderfolgenden Messungen integriert. Der Verlauf bleibt bis zu zehn Minuten im Arbeitsspeicher. Unterbrechungen über 15 Sekunden starten ein neues Zeitfenster.
- Die experimentellen Abfragen für die Heizung (224345), Akkupumpe (224867) und mittlere Temperatur (22491B) basieren auf dem [Polestar-2-Signalsatz von OBDb](https://github.com/OBDb/Polestar-2/tree/main/signalsets/v3) unter [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Die Umsetzung verwendet kW und eigene Plausibilitätsgrenzen. Die verfügbaren Heizungsbeispiele zeigen nur Nullwerte. Im Fahrzeug unter **Menü → Diagnose** bei kaltem und warmem Akku prüfen.

| Vorkonditionierung | Energiedetektiv |
| --- | --- |
| ![Vorkonditionierung im Winterbeispiel](docs/screenshots/preconditioning.png) | ![Energie im Winterbeispiel](docs/screenshots/energy.png) |

## Lokal bauen und starten

Der Stand im Repository ist Version **0.12**. Die App ist in Kotlin mit Jetpack Compose geschrieben und benötigt Android Automotive OS ab API 29. Zum Bauen sind JDK 17, Android SDK 35 und Build Tools 35.0.0 erforderlich.

1. Das Repository in Android Studio öffnen. Als Ziel ein Automotive-AVD wählen und **Run** drücken.
2. Alternativ `./gradlew testDebugUnitTest lintDebug assembleDebug` im Repository ausführen. Die Debug-APK liegt unter `app/build/outputs/apk/debug/`.

Auf dem eingerichteten Mac startet `./dev emulator` das Profil `Polarwerte_AAOS`. Mit `./dev install` lässt sich die App auf dem laufenden Emulator installieren und öffnen. `./dev` baut zusätzlich ein Debug-Bundle. Der Robolectric-Test `RenderTest` schreibt die Übersicht nach `app/build/reports/testDebugUnitTest/portrait.png`.

## Prüfen im Fahrzeug

1. **Übersicht** zeigt Ladebereitschaft, Akkuleistung, Leistungslimit und Akkutemperatur. Die Akkuleistung ist der vorzeichenbehaftete Momentanwert des Hochvolt-Akkus. Der Leistungsverlauf in Übersicht und Fahrt zeigt die letzten zwei oder fünf Minuten. Orange steht für Entnahme, Blau für Leistung in den Akku. Messlücken bleiben leer. Der Verlauf bleibt bei kurzen Verbindungsabbrüchen im Speicher. Beim manuellen Trennen, beim Wechsel zur Demo oder beim Prozessende wird er gelöscht. Die Ladebereitschaft entspricht der aktuellen Ladegrenze des Batteriemanagementsystems (BMS). Das Leistungslimit ist die Entladegrenze des BMS. Falls der wärmste Akkusensor nicht verfügbar ist, zeigt die App die Durchschnittstemperatur aus OBD2 oder Android Automotive, sofern vorhanden.
2. **Batterie** zeigt Hochvolt-Akku, Laden und 12-V-Batterie. **Batteriekarte** öffnet eine eigene Seite. Bei bestehender OBD2-Verbindung startet dort eine Messung mit bis zu 108 Zellspannungen und 54 Temperatursensoren. Beim Verlassen der Karte endet die Abfrage nach dem laufenden Befehl. In der Karte zwischen **Zellspannung** und **Temperatur** wechseln und eine Messgruppe für Einzelwerte antippen. Jede Gruppe zeigt ihre kleinste und größte gültige Messung im Kopf. Minimum, Maximum und Spreizung beziehen sich auf die gültigen Werte der aktuellen Messung. Die Positionen im Akku sind unbekannt. Die Karte folgt der Diagnosereihenfolge.
3. **Fahrt** zeigt Geschwindigkeit, Fahrstufe, Kilometerstand und Messwerte zum Antrieb.
4. Unter **Menü → Verbindung** nur im Stand nach dem eigenen BLE-ELM327 suchen. Andere OBD-Apps vorher trennen. Android 10 und 11 verlangen dafür eine Standortfreigabe. Die App liest keinen Standort und sendet zum Fahrzeug ausschließlich UDS-22-Lesebefehle. Nach der Auswahl hält ein Vordergrunddienst die Verbindung auch beim App-Wechsel. **Verbindung trennen** oder **Trennen** in der Benachrichtigung beendet die Sitzung und löscht die lokal gespeicherte Adapteradresse. Ab Android 13 Benachrichtigungen zulassen, damit diese Aktion sichtbar ist. Bei einer Unterbrechung versucht die App nach 2 bis 60 Sekunden erneut zu verbinden. Nach einem Neustart der App wird eine aktive Sitzung fortgesetzt. Wenn Android den Bildschirm als inaktiv meldet, pausieren neue Messrunden bis zum Aufwachen. Das Verhalten im Tiefschlaf hängt vom Fahrzeug ab. Über **Fahrzeugzugriff anfragen** lassen sich die Freigaben für Android Automotive anfragen. **Demo starten** zeigt simulierte Werte.
5. Über **Menü → Diagnose** lassen sich die einzelnen Signale, OBD-Befehle, Antwortlängen und kurze Fehlerdetails prüfen. **Menü → Export** speichert eine Momentaufnahme der zwölf ausgewählten Android-Automotive-Signale als JSON oder CSV lokal in Downloads. Die App bleibt im Dunkelmodus und enthält keine Netzwerkberechtigung.

Die APK unter app/build/outputs/apk/debug ist für Entwicklung und Tests signiert. Die AAB-Datei unter app/build/outputs/bundle/debug ist kein veröffentlichungsfertiger Release. Installation auf dem Polestar und Zugriff auf reale Signale bleiben zu prüfen.

## Fahransicht in 0.10

Die einzige Startaktivität ist die AndroidX CarAppActivity. Ein kompatibler AAOS-Template-Host ist erforderlich. Ab Car App API 6 gibt es vier Registerkarten. Die Übersicht zeigt BMS-Ladestand, aktuelle Akkuleistung, Leistungsgrenzen, Temperatur und Reichweite. Der Tacho-Ladestand erscheint kleiner unter dem BMS-Wert. Die Fahransicht verwendet eine Liste mit großen Zeilensymbolen, Messwerten und orangefarbenen bzw. grauen Akzenten. Ab Car App API 7 stehen die Messwerte in der primären Titelzeile. Die Schriftgröße wird vom Host bestimmt. Batterie zeigt BMS-Ladestand, die aktuelle Akkuleistung mit Flussrichtung und die Hochvolt-Daten, 12 V die vier Werte der Bordbatterie und Fahrt die aktuelle Akkuleistung sowie Fahrzeug- und Antriebsdaten. Positive Leistung bedeutet Entladen, negative Leistung Laden oder Rekuperation. Auf älteren Hosts bleibt die Übersicht verfügbar.

Im Stand führen **Alle Werte**, **Batterie** oder **Fahrdetails** zur ausführlichen Oberfläche. In der ausführlichen Übersicht im Stand werden die sechs Hauptwerte als großes Raster mit zwei Spalten angezeigt. Dort sind auch die Ladedaten, die Inverterspannung und die Diagnose zu finden. **Batteriekarte** öffnet die Zell- und Temperaturansicht. Bei aktiven UX-Einschränkungen schließt sich diese und die Fahransicht bleibt sichtbar. Im Stand erscheinen die Tasten wieder. Beide Ansichten verwenden dieselbe OBD2-Sitzung.

Die BMS-Grenzen für Laden und Entladen sind Momentaufnahmen in kW. Die tatsächliche Ladeleistung kann niedriger sein. Die Temperatur stammt vom wärmsten Sensor oder ersatzweise aus dem ausdrücklich gekennzeichneten AAOS-Durchschnitt. BMS-Ladestand und Anzeige im Kombiinstrument bleiben getrennt. Fehlende und veraltete Werte erscheinen als „—“.

Die App meldet sich beim Host als IoT-App an. Die Einstufung für OBD2 ist nicht bestätigt. Die eigenen Diagnoseansichten gehen über die in [PE-1](https://developer.android.com/docs/quality-guidelines/car-app-quality) vorgesehenen Ausnahmen für Setup, Einstellungen und Anmeldung hinaus. Dies ist ein technischer Prototyp ohne bestätigte Play-Zulassung.

![Fahransicht im Emulator mit simulierten Werten](docs/screenshots/driving.png)

## Messwerte

Bei fehlender OBD2-Leistung verwendet die App die umgerechnete AAOS-Laderate mit umgekehrtem Vorzeichen. Der Ladestand in der Übersicht kann aus Energieinhalt und aktueller Kapazität berechnet werden. Ohne gültige Daten erscheint kein leerer Akku. Die Geschwindigkeit stammt aus der jüngsten gültigen Messung. Die Diagnose zeigt das Alter der OBD2-Messwerte an. Veraltete Werte werden ausgeblendet.

Die App fragt die Akkuleistung bei sichtbarer Oberfläche möglichst alle 1,5 Sekunden und im Hintergrund frühestens alle fünf Sekunden ab. Langsamere Messgruppen wechseln sich ab. Die tatsächliche Rate hängt vom Adapter ab. Beim Ausblenden der App bleibt die OBD2-Messung aktiv, während die AAOS-Abonnements und die Batteriekarte pausieren.

## Weitere Dokumentation

- [Interner Google-Play-Test und signierte Builds](PLAY.md)
- [Prüfplan für den Polestar 2](docs/vehicle-validation.md)
- [Polarwerte für iPhone, iPad und Mac](https://github.com/Addi90/Polarwerte)
