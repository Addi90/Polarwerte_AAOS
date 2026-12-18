# Polarwerte für Android Automotive OS

## Erster Versuch im Polestar 2

Eine kleine, native Test-App soll im geparkten Fahrzeug klären, welche Daten eine normale App auf diesem Softwarestand lesen kann. Zuerst im [Polestar-Emulator](https://www.polestar.com/global/developer/) testen. Für das echte Fahrzeug die Kompatibilität mit einem [internen Google-Play-Test](https://developer.android.com/training/cars/testing) prüfen. Der [Prototyp 0.1](../README.md) ist implementiert. Die Installation im Polestar und die Verfügbarkeit der Messwerte sind noch offen.

1. Nur die benötigten Leseberechtigungen anfordern. Mit [CarPropertyManager.getPropertyList()](https://developer.android.com/reference/android/car/hardware/property/CarPropertyManager) die für die App sichtbaren Eigenschaften auflisten. Fehlende Berechtigungen und derzeit nicht verfügbare Werte unterscheiden. Eine fehlende Eigenschaft beweist nicht, dass die Hardware fehlt.
2. Name, ID, Bereich, Typ, Einheit soweit bekannt, Zeitstempel, Messwert, Status und unterstützte Aktualisierungsrate anzeigen. Einen lokalen Export ohne VIN oder Standort anbieten.
3. Energieinhalt, Kapazität, Batterieleistung samt Vorzeichen, Ladekabel, Geschwindigkeit, Gang und Zündung prüfen. Reichweite, Außentemperatur, nutzbare Kapazität und Restladezeit separat verifizieren. Mit Fahrerdisplay und Polarwerte auf dem iPhone vergleichen. [Car Stats Viewer](https://github.com/Ixam97/CarStatsViewer) als Referenz nutzen.
4. BLE-Suche und Verbindung mit dem OBD2-Adapter unabhängig testen. Zellspannungen, Temperaturen, SoH und Ladegrenzen nur bei bestätigter Verfügbarkeit anzeigen. Falls BLE gesperrt ist, eine optionale Verbindung zum iPhone untersuchen.
5. Erst danach Fahrtbilanz, Ladekurven und Akkuansichten planen. Datenquelle und Alter je Wert kennzeichnen. Unterstützung während der Fahrt und mögliche Veröffentlichung getrennt prüfen.

## Abnahme 0.8 im geparkten Fahrzeug

1. Adapter auswählen, Messwerte und Zeitstempel prüfen. Über Home zu einer anderen App wechseln und nach zwei Minuten zurückkehren. Die Sitzung und der Verlauf sollen ohne erneute Auswahl weiterlaufen. Auch nach Entfernen der Aufgabe aus der Übersicht prüfen.
2. Einen kurzen Adapterausfall simulieren. Wiederverbindung und Messlücke prüfen. Danach über die Benachrichtigung trennen. Nach mindestens einer Minute und erneutem Öffnen darf keine automatische Verbindung beginnen.
3. Fahrzeug verriegeln und Schlafverhalten mit und ohne Adapter vergleichen. Prüfen, ob Abfragen ruhen, der 12-V-Verbrauch unauffällig bleibt und die App nach dem Aufwecken wieder Daten erhält. Bis zur Prüfung bei längerem Parken manuell trennen.
4. Vorzeichen der Akkuleistung beim Laden und ohne Ladegerät prüfen. Prozentwerte mit Fahrerdisplay vergleichen. Rohwert 700 bei Temperaturen nahe 0 °C gesondert prüfen. Wie die iOS-Version behandelt 0.8 ihn als fehlenden Wert.
5. Lesbarkeit, Bedienflächen, Systemleisten und Hintergrunddienst auf dem tatsächlichen Softwarestand prüfen. Keine Bedienung während der Fahrt.

## Fahransicht 0.10 im AAOS-Emulator

1. Im Stand über Übersicht, Alle Werte, Menü und Verbindung die Demo starten. Mit Zurück zur Fahransicht wechseln und die Batteriekarte öffnen.
2. Nur im Emulator mit `adb -e shell cmd car_service emulate-driving-state drive` die Fahrt simulieren. Die Karte muss sich schließen. Die aktuelle Akkuleistung, beide Leistungsgrenzen, Temperatur und zwei getrennte Ladestände müssen ohne Tasten sichtbar sein.
3. Mit `adb -e shell cmd car_service emulate-driving-state park` wieder in den Stand wechseln. Alle Werte und Batteriekarte müssen wieder aufrufbar sein. Ab Car App API 6 außerdem Batterie, 12 V und Fahrt sowie die zugehörigen Detailtasten prüfen.
4. Im Bundle darf nur die AndroidX CarAppActivity als ablenkungsoptimiert gekennzeichnet sein. Der Emulatortest bestätigt keine Freigabe für den Polestar.
