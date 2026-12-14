# Polarwerte 0.7 für Android Automotive OS

Native Test-App in Kotlin und Jetpack Compose für das geparkte Fahrzeug. Sie nutzt den Dienst android.car und erfordert Android Automotive ab API 29. Sie läuft unabhängig von der iPhone-App. Es gibt keine Freigabe für die Nutzung während der Fahrt.

## Auf diesem Mac

Im Terminal in den Ordner Android wechseln. Der Starter verwendet das lokale SDK unter ~/Library/Android/sdk sowie Corretto 17 unter ~/Library/Android. Die übrigen Projekte und die globale Java-Konfiguration bleiben unverändert.

- `./dev` führt Tests, Lint, APK- und Bundle-Build aus.
- `./dev studio` öffnet das Projekt in Android Studio unter ~/Applications. Falls beim ersten Start gefragt wird, das vorhandene SDK und als Gradle-JDK den Ordner ~/Library/Android/amazon-corretto-17.jdk/Contents/Home auswählen.
- `./dev emulator` startet das Profil Polarwerte_AAOS (Google Automotive, ARM64, API 33, Hochformat).
- `./dev install` installiert und öffnet die App auf einem laufenden einzelnen Emulator.
- Auf anderen Rechnern das Verzeichnis Android in Android Studio öffnen. JDK 17, Android SDK 35 und Build Tools 35.0.0 verwenden. Den Build mit `./gradlew testDebugUnitTest lintDebug assembleDebug bundleDebug` ausführen.

In Android Studio das Gerät **Polarwerte AAOS** wählen und **Run** drücken. Installation und Start wurden mit diesem Profil und Software-Grafik geprüft. Beim ersten Start waren fünf simulierte Messwerte ohne zusätzliche Freigabe sichtbar. Das Google-Profil dient als Ersatz für das nur als x86_64 angebotene Polestar-Image. Die UI-Tests laufen mit Robolectric unter API 33. Das Vorschaubild entsteht unter app/build/reports/testDebugUnitTest/portrait.png.

## Prüfen im Fahrzeug

1. **Übersicht** zeigt Ladebereitschaft, Akkuleistung, Leistungslimit und Akkutemperatur. Die Akkuleistung ist der vorzeichenbehaftete Momentanwert des Hochvolt-Akkus. Der Leistungsverlauf in Übersicht und Fahrt zeigt die letzten zwei oder fünf Minuten. Orange steht für Entnahme, Blau für Leistung in den Akku. Messlücken bleiben leer. Der Verlauf wird beim Trennen verworfen und nicht dauerhaft gespeichert. Die Ladebereitschaft entspricht der aktuellen Ladegrenze des Batteriemanagementsystems (BMS). Das Leistungslimit ist die Entladegrenze des BMS. Falls der wärmste Akkusensor nicht verfügbar ist, zeigt die App die Durchschnittstemperatur aus Android Automotive, sofern vorhanden.
2. **Batterie** zeigt Hochvolt-Akku, Laden und 12-V-Batterie. **Batteriekarte** öffnet eine eigene Seite. Bei bestehender OBD2-Verbindung startet dort eine Messung mit bis zu 108 Zellspannungen und 54 Temperatursensoren. Beim Verlassen der Karte endet die Abfrage nach dem laufenden Befehl. In der Karte zwischen **Zellspannung** und **Temperatur** wechseln und eine Messgruppe für Einzelwerte antippen. Jede Gruppe zeigt ihre kleinste und größte gültige Messung im Kopf. Minimum, Maximum und Spreizung beziehen sich auf die gültigen Werte der aktuellen Messung. Die Positionen im Akku sind unbekannt. Die Karte folgt der Diagnosereihenfolge.
3. **Fahrt** zeigt Geschwindigkeit, Fahrstufe, Kilometerstand und Messwerte zum Antrieb.
4. Unter **Menü → Verbindung** nur im Stand nach dem eigenen BLE-ELM327 suchen. Andere OBD-Apps vorher trennen. Android 10 und 11 verlangen dafür eine Standortfreigabe. Die App liest keinen Standort und sendet zum Fahrzeug ausschließlich UDS-22-Lesebefehle. Die Verbindung bleibt beim Seitenwechsel bestehen und endet beim Verlassen der App oder beim Trennen. Über **Fahrzeugzugriff anfragen** lassen sich die Freigaben für Android Automotive anfragen. **Demo starten** zeigt simulierte Werte.
5. Über **Menü → Diagnose** lassen sich die einzelnen Signale prüfen. **Menü → Export** speichert eine Momentaufnahme der zwölf ausgewählten Android-Automotive-Signale als JSON oder CSV lokal in Downloads. Die App bleibt im Dunkelmodus und enthält keine Netzwerkberechtigung.

Die APK unter app/build/outputs/apk/debug ist für Entwicklung und Tests signiert. Die AAB-Datei unter app/build/outputs/bundle/debug ist kein veröffentlichungsfertiger Release. Installation auf dem Polestar und Zugriff auf reale Signale bleiben zu prüfen.

## Google Play

[Interner Automotive-Test und signierte Builds](PLAY.md)
