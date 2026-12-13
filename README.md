# Polarwerte 0.1 für Android Automotive OS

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

1. Im Stand **Signale → Zugriff anfragen** öffnen. Das System entscheidet, welche Daten verfügbar sind. Der Abruf erfolgt im Vordergrund etwa einmal pro Sekunde. Die Messwerte stammen aus einzelnen Abfragen und sind nicht zwingend zeitgleich.
2. **Explorer** zeigt zusätzlich Metadaten anderer sichtbarer Eigenschaften. Der Zeitstempel basiert auf dem Android-Messzeitpunkt und der aktuellen Systemuhr. Die angegebene Rate ist der vom Fahrzeug gemeldete Bereich. Fehlender Zugriff, fehlende Sichtbarkeit und vorübergehend fehlende Messwerte werden unterschieden.
3. **Export** schreibt eine Momentaufnahme der zwölf gezielt ausgewählten Signale mit Status und deutscher Anzeigeformatierung in den lokalen Downloads-Ordner. JSON und CSV enthalten keine VIN, Standorte, Bluetooth-Adressen oder unbekannten Herstellerdaten. Bei einigen Fahrzeugen ist der Downloads-Ordner über die Bedienoberfläche nicht erreichbar.
4. **BLE** sucht nach Freigabe zehn Sekunden nach Geräten. Nur den eigenen Adapter auswählen. Android 10 und 11 verlangen für BLE-Scans eine Standortfreigabe. Die App liest keinen Standort. Der Test prüft die GATT-Verbindung und bekannte serielle Dienste, schließt die Verbindung anschließend und sendet keine OBD-Befehle. Ein erkannter Dienst allein bestätigt keine funktionierende Fahrzeugdiagnose.
5. **Demo starten** zeigt synthetische Fahrzeugwerte. BLE bleibt ein echter, manuell gestarteter Test. Die App enthält keine Netzwerkberechtigung.

Die APK unter app/build/outputs/apk/debug ist für Entwicklung und Tests signiert. Die AAB-Datei unter app/build/outputs/bundle/debug ist kein veröffentlichungsfertiger Release. Installation auf dem Polestar und Zugriff auf reale Signale bleiben zu prüfen.

## Google Play

[Interner Automotive-Test und signierte Builds](PLAY.md)
