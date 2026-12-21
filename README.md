# SnapScan

**Dokumentenscanner für Android ab Version 9 · Version 1.0 „Midnight“**

SnapScan erstellt mehrseitige PDFs aus Kameraaufnahmen und vorhandenen Bildern. Die App verarbeitet Dokumente direkt auf dem Gerät. Auch die Texterkennung für Deutsch und Englisch funktioniert offline.

## Installation

Die Installationsdatei für Version 1.0 heißt `SnapScan-v1.0.apk`. Öffne sie auf deinem Android-Gerät. „Midnight“ bezeichnet das Design dieser Version.

Ein Update setzt denselben Signierschlüssel voraus. Falls Android eine ältere Testinstallation nicht aktualisieren kann, sichere deine Entwürfe vor einer Deinstallation als PDF.

## Funktionen

- Dokumentränder automatisch erkennen, Perspektive korrigieren und Bildqualität anpassen
- Seiten sortieren, drehen oder ersetzen und Änderungen rückgängig machen
- Mehrere Entwürfe getrennt bearbeiten und später fortsetzen
- Scans in Ordnern organisieren, durchsuchen und als Favoriten markieren
- Durchsuchbare PDFs oder einzelne JPGs speichern, teilen und drucken
- Vorhandene PDFs zusammenführen oder ausgewählte Seiten als neue PDF speichern

## Entwicklung

| Version | Meilenstein |
| --- | --- |
| 0.1–0.3 | Erste Version als „Foto PDF“ mit Kamera, Galerieimport und mehrseitigen Dokumenten |
| 0.4–0.5 | Automatische Randerkennung, perspektivischer Zuschnitt und Bildfilter |
| 0.6–0.6.1 | Exportoptionen, Teilen und Drucken sowie Umbenennung in SnapScan |
| 0.7 | Dokumentenverwaltung, PDF-Import und automatisch gespeicherter Entwurf |
| 0.8 | Offline-Texterkennung und durchsuchbare PDFs |
| 0.9 Beta | Werkzeuge zum Zusammenführen und Aufteilen von PDFs |
| **1.0** | **Midnight-Design, neue Navigation, mehrere Entwürfe und Wiederholen von Änderungen** |

## Bauen und testen

Der Build benötigt Linux mit Bash, JDK 17, Android SDK Platform 35 und Build Tools 35.0.0. Setze `ANDROID_HOME` auf das Android-SDK. Für den ersten Build werden außerdem `curl`, `zip`, `unzip` und eine Internetverbindung benötigt.

| Befehl | Ergebnis |
| --- | --- |
| `./test.sh` | Java-Tests ausführen, nur JDK erforderlich |
| `./build.sh` | `SnapScan-v1.0.apk` im Projektordner erstellen |

Für lokale Builds erzeugt das Skript bei Bedarf einen Testschlüssel unter `~/.android/fotopdf-test.jks`. Bewahre den Schlüssel für spätere Updates sicher außerhalb des Repositorys auf.

## Abhängigkeiten

SnapScan nutzt Tesseract über tess-two für die Texterkennung und PdfBox-Android für die PDF-Werkzeuge. Das Build-Skript prüft die Downloads anhand ihrer SHA-256-Prüfsummen. Die Lizenzhinweise der verwendeten Bibliotheken und Sprachmodelle liegen unter [licenses/](licenses/).
