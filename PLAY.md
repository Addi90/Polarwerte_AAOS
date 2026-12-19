# Polarwerte im internen Test

Version 0.12 verwendet die IoT-Kategorie und eine eigene geparkte Diagnoseaktivität. Vor Veröffentlichung die [Google-Play-Vorgaben IT-1 und PE-1](https://developer.android.com/docs/quality-guidelines/car-app-quality) prüfen. Die Parkbeschränkung allein erfüllt PE-1 für eine eigene Batteriekarte nicht.

## Erster Upload

1. In der [Play Console](https://play.google.com/console/) das eigene verifizierte Entwicklerkonto öffnen. Für eine neue App „Polarwerte“, Deutsch (Deutschland), App und kostenlos wählen. Den Paketnamen `de.polarwerte.explorer` vor dem ersten Upload prüfen. Die Verfügbarkeit des Namens bestätigt erst Google Play.
2. Unter **Erweiterte Einstellungen → Formfaktoren** Android Automotive OS hinzufügen und den eigenen Automotive-Track auswählen. Falls die Konsole zuerst ein Testartefakt benötigt, den internen Test als Entwurf anlegen und die Formfaktor-Einstellungen danach vervollständigen. Nur zutreffende Erklärungen bestätigen. Diagnose-Apps sind keine eigenständige öffentlich gelistete Fahrzeugkategorie.
3. Unter **Testen → Interner Test** den Android-Automotive-OS-Track prüfen. Unter **Tester** eine E-Mail-Liste mit genau dem Google-Konto speichern, das im Play Store des Fahrerprofils angemeldet ist.
4. Eine neue interne Version mit Play App Signing anlegen. Für eine neue App kann Google den App-Signaturschlüssel erzeugen. Das signierte Release-Bundle `Polarwerte-upload.aab` hochladen. Der lokale Schlüssel dient nur dem Upload. Die Dateien aus dem Schlüsselordner gehören nicht in die Konsole.
5. Als Versionshinweise den deutschen Text aus `release-notes.txt` verwenden. Bei Bedarf die Grafiken und die vier Screenshots im Upload-Ordner ergänzen. Paketname, Versionscode, Formfaktor, Gerätekompatibilität und Testerliste prüfen. Nur den internen Test starten.
6. Den Teilnehmerlink auf der Testerseite kopieren und am Mac oder Smartphone mit dem Google-Konto des Autos öffnen. Dem Test beitreten. Die Bereitstellung kann beim ersten Mal mehrere Stunden dauern.
7. Im geparkten Fahrzeug mit demselben Konto den Play Store öffnen. Falls die App nicht in der Suche erscheint, nach dem Beitritt auf dem Mac den [direkten Play-Store-Link](https://play.google.com/store/apps/details?id=de.polarwerte.explorer) öffnen und den Polestar als Installationsziel wählen, sofern er angeboten wird.
8. Falls der Polestar fehlt, zuerst im Gerätekatalog der Play Console nach dem Fahrzeug suchen und Ausschlussgründe prüfen. Danach Konto, Fahrerprofil, Testbeitritt und Track kontrollieren. Die App verlangt Android Automotive OS ab API 29. Der Emulator bestätigt keine Kompatibilität mit einem bestimmten Fahrzeug.

## Weitere Builds auf diesem Mac

- Vor jedem neuen Upload den versionCode in `app/build.gradle` erhöhen. Version 0.12 verwendet `versionCode 12`.
- `./play-bundle` führt Release-Tests, Lint, Build, Signaturprüfung und Validierung mit bundletool 1.18.3 aus. Das Ergebnis liegt unter `app/build/outputs/play/Polarwerte-upload.aab`. Die normale Gradle-Ausgabe unter `bundle/release` ist unsigniert.
- Der lokale Ordner `~/.android/polarwerte-upload/` enthält den privaten PKCS12-Schlüssel und sein Passwort in separaten Dateien. Beide sind nur für den Benutzer lesbar. Den Ordner verschlüsselt sichern und nicht teilen. Nur bei einer komplett neuen App ohne bestehenden Schlüssel ist `./play-bundle --init` vorgesehen.
- Für einen anderen Mac JDK 17, Android SDK 35 und [bundletool](https://github.com/google/bundletool/releases/tag/1.18.3) bereitstellen. BUNDLETOOL kann auf die JAR-Datei und POLARWERTE_KEYS auf den wiederhergestellten Schlüsselordner zeigen.

## Referenzen

[Verteilung für Fahrzeuge](https://developer.android.com/training/cars/distribute) · [Interner Test](https://support.google.com/googleplay/android-developer/answer/9845334?hl=de) · [App-Signatur](https://developer.android.com/studio/publish/app-signing)
