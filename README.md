# Radiowecker

<img src="ic_launcher-web.png" width="96" align="right" alt="Radiowecker icon">

Android-Radiowecker: Uhr, Bildschirmschoner und Internetradio mit Weckfunktion.

Quellcode: <https://github.com/jb-io/apk.radiowecker>

> **Fork-Hinweis:** Radiowecker ist ein Fork von
> **[Nightdream](https://github.com/firebirdberlin/nightdream)** (Night Clock) von
> Stefan Fruhner ([firebirdberlin](https://github.com/firebirdberlin)).
> Der gesamte ursprüngliche Funktionsumfang stammt aus dem Originalprojekt – vielen Dank an
> den Autor und alle Mitwirkenden! Wer das Originalprojekt unterstützen möchte, findet die
> Möglichkeiten im [Nightdream-Repository](https://github.com/firebirdberlin/nightdream).
>
> Dieser Fork ist kein offizielles Produkt des Originalprojekts. Fehler in diesem Fork bitte
> nicht beim Originalprojekt melden.

## Unterschiede zum Original

- App-Name: **Radiowecker**
- Paket / Application-ID: `de.jbio.radiowecker` (statt `com.firebirdberlin.nightdream`),
  lässt sich parallel zur Original-App installieren
- Neues Launcher-Icon (Quelle: [`misc/icon/foreground.svg`](misc/icon/foreground.svg))
- Wetterfunktion entfernt (inkl. Wettervorhersage, Pollenflug, Luftqualität und
  Standortberechtigung); die App kontaktiert keine Wetterdienste mehr
- Ohne Google Play Services: keine Build-Flavors mehr, kein Billing, kein Chromecast,
  keine In-App-Bewertung; alle Funktionen sind ohne Kauf verfügbar
- Ortsanzeige der Fotos in der Diashow entfernt (Reverse-Geocoding über OpenStreetMap
  Nominatim, Berechtigung für Medien-Standort)
- AVM-FRITZ!Box-Smart-Home-Anbindung entfernt; die Berechtigung für das lokale Netzwerk wird
  jetzt beim Abspielen eines Radiosenders im lokalen Netzwerk angefragt
- Keine Bewertungsaufforderung und keine Links zur Bewertung im Google Play Store

Die vollständige Liste der Änderungen steht in [`NOTICE`](NOTICE) und in der Git-Historie.

## Funktionen (aus dem Original übernommen)

- Digitale und analoge Uhr mit automatischer Helligkeit, Nachtmodus (AMOLED-schwarz)
- Bildschirmschoner (Daydream)
- Wecker mit Internetradio-Sendern als Weckton
- Widgets, Benachrichtigungen, Akkustatus

## Bauen

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

## Upstream-Änderungen übernehmen

Das Originalprojekt ist als Remote `upstream` eingetragen:

```bash
git fetch upstream
git merge upstream/master
```

## Berechtigungen

Siehe [Nightdream README](https://github.com/firebirdberlin/nightdream#permissions-explained) –
die Berechtigungen sind unverändert.

## Lizenz

Radiowecker steht wie das Original unter der
**GNU General Public License v3.0** (oder später) – siehe [`LICENSE`](LICENSE).

- Copyright © 2013–2026 Stefan Fruhner und die Nightdream-Mitwirkenden (Original)
- Copyright © 2026 Die Radiowecker-Mitwirkenden (Änderungen)

Die Copyright-Hinweise in den Quelldateien des Originals bleiben unverändert erhalten.
Abgeleitete Werke müssen ebenfalls unter der GPLv3 veröffentlicht werden, inklusive Quellcode.
