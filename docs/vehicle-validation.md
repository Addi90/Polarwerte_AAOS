# Polarwerte für Android Automotive OS

## Erster Versuch im Polestar 2

Eine kleine, native Test-App soll im geparkten Fahrzeug klären, welche Daten eine normale App auf diesem Softwarestand lesen kann. Zuerst im [Polestar-Emulator](https://www.polestar.com/global/developer/) testen. Für das echte Fahrzeug die Kompatibilität mit einem [internen Google-Play-Test](https://developer.android.com/training/cars/testing) prüfen. Der [Prototyp 0.1](../README.md) ist implementiert. Die Installation im Polestar und die Verfügbarkeit der Messwerte sind noch offen.

1. Nur die benötigten Leseberechtigungen anfordern. Mit [CarPropertyManager.getPropertyList()](https://developer.android.com/reference/android/car/hardware/property/CarPropertyManager) die für die App sichtbaren Eigenschaften auflisten. Fehlende Berechtigungen und derzeit nicht verfügbare Werte unterscheiden. Eine fehlende Eigenschaft beweist nicht, dass die Hardware fehlt.
2. Name, ID, Bereich, Typ, Einheit soweit bekannt, Zeitstempel, Messwert, Status und unterstützte Aktualisierungsrate anzeigen. Einen lokalen Export ohne VIN oder Standort anbieten.
3. Energieinhalt, Kapazität, Batterieleistung samt Vorzeichen, Ladekabel, Geschwindigkeit, Gang und Zündung prüfen. Reichweite, Außentemperatur, nutzbare Kapazität und Restladezeit separat verifizieren. Mit Fahrerdisplay und Polarwerte auf dem iPhone vergleichen. [Car Stats Viewer](https://github.com/Ixam97/CarStatsViewer) als Referenz nutzen.
4. BLE-Suche und Verbindung mit dem OBD2-Adapter unabhängig testen. Zellspannungen, Temperaturen, SoH und Ladegrenzen nur bei bestätigter Verfügbarkeit anzeigen. Falls BLE gesperrt ist, eine optionale Verbindung zum iPhone untersuchen.
5. Erst danach Fahrtbilanz, Ladekurven und Akkuansichten planen. Datenquelle und Alter je Wert kennzeichnen. Unterstützung während der Fahrt und mögliche Veröffentlichung getrennt prüfen.
