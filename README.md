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
- Webhooks: Wecker-Ereignisse können konfigurierbare URLs aufrufen (siehe unten)
- REST API: Wecker lassen sich über das lokale Netzwerk lesen und einstellen (siehe unten)
- MQTT: Wecker, Wecker-Ereignisse und Gerätestatus per MQTT, Steuerung der Wecker und
  Home-Assistant-Discovery (siehe unten)

Die vollständige Liste der Änderungen steht in [`NOTICE`](NOTICE) und in der Git-Historie.

## Funktionen (aus dem Original übernommen)

- Digitale und analoge Uhr mit automatischer Helligkeit, Nachtmodus (AMOLED-schwarz)
- Bildschirmschoner (Daydream)
- Wecker mit Internetradio-Sendern als Weckton
- Widgets, Benachrichtigungen, Akkustatus

## Webhooks

Unter *Einstellungen → Webhooks* lässt sich pro Wecker-Ereignis eine URL hinterlegen
(leer = aus), z.B. für Home Assistant oder Node-RED:

| Ereignis        | Auslöser                                                       |
|-----------------|----------------------------------------------------------------|
| `alarm_changed` | Wecker angelegt, geändert, (de)aktiviert oder gelöscht         |
| `alarm_started` | Wecker beginnt zu klingeln                                     |
| `alarm_stopped` | Wecker vom Nutzer beendet                                      |
| `alarm_snoozed` | Schlummern (manuell oder automatisch nach dem Klingel-Timeout) |
| `alarm_expired` | Wecker endet ohne Nutzeraktion (letzter Schlummerzyklus erreicht bzw. Radio-Timeout) |

Methode `POST` (Standard) sendet einen JSON-Body, `GET` hängt die wichtigsten Felder als
Query-Parameter an. Beispiel:

```json
{
  "event": "alarm_started",
  "timestamp": "2026-12-07T06:30:00.123+01:00",
  "timestampMillis": 1796621400123,
  "test": false,
  "alarm": {
    "id": 3, "name": "Arbeit", "time": "06:30", "hour": 6, "minute": 30, "second": 0,
    "enabled": true, "recurring": true, "days": ["MONDAY", "TUESDAY"], "vibrate": false,
    "radioStationIndex": 1, "radioStationName": "Radio Eins", "autoSnoozeCount": 0
  }
}
```

Vollständige Beschreibung des Formats: [`docs/webhooks.md`](docs/webhooks.md).
Webhooks werden „fire and forget" gesendet (5 s Timeout, 1 Wiederholung) und beeinflussen
den Wecker nicht. Ziele im lokalen Netzwerk benötigen ab Android 17 die Berechtigung für das
lokale Netzwerk; sie wird beim Speichern einer lokalen URL angefragt.

## REST API

Unter *Einstellungen → REST API* startet die App einen kleinen HTTP-Server (Standard-Port
`8080`), über den sich Wecker per JSON lesen, anlegen, ändern und löschen lassen, z.B. aus
Home Assistant. Der Server läuft in einem dauerhaften Vordergrunddienst; die erreichbare
Adresse steht in den Einstellungen und in der Benachrichtigung.

```bash
curl http://192.168.1.5:8080/api/v1/alarms
curl -X PATCH http://192.168.1.5:8080/api/v1/alarms/3 \
     -H 'Content-Type: application/json' -d '{"enabled":false}'
```

Endpunkte: `/api/v1/status`, `/api/v1/radio-stations`, `/api/v1/alarms[/{id}]`
(`GET`, `POST`, `PUT`, `PATCH`, `DELETE`) sowie `/api/v1/alarms/active/stop|snooze`.

**Es gibt keine Authentifizierung.** Als Schutz ist „Nur lokales Netzwerk" standardmäßig an
(Client-Adresse und `Host`-Header müssen lokal sein), und ändernde Anfragen benötigen
`Content-Type: application/json` (schützt vor Webseiten im Browser). Ab Android 17 wird die
Berechtigung für Geräte in der Nähe (lokales Netzwerk) benötigt, um Verbindungen anzunehmen.
Vollständige Beschreibung: [`docs/rest-api.md`](docs/rest-api.md).

## MQTT

Unter *Einstellungen → MQTT* verbindet sich die App mit einem MQTT-Broker (MQTT 3.1.1,
optional TLS und Benutzer/Passwort). Der Client läuft im selben Vordergrunddienst wie die
REST API und verbindet sich bei Verbindungsabbruch automatisch neu (exponentielles Backoff,
sofort bei neuem Netzwerk).

| Topic                         | Inhalt                                                            |
|-------------------------------|-------------------------------------------------------------------|
| `<basis>/availability`        | `online` / `offline` (retained, Last Will)                        |
| `<basis>/state`               | Gerätestatus als JSON: Akku, Display, Stromquelle, Uptime, Ladeempfehlung, Radio, nächster Wecker (retained) |
| `<basis>/<feld>`              | Einzelwerte des Status (optional, retained)                         |
| `<basis>/alarms[/<id>]`       | Wecker im Format der REST API (retained)                            |
| `<basis>/event`               | Wecker-Ereignisse im Webhook-Format                                 |
| `<basis>/cmd/...`             | Befehle: `alarms/create`, `alarms/<id>/set` (JSON oder `ON`/`OFF`), `alarms/<id>/delete`, `alarm/stop`, `alarm/snooze`, `refresh` |
| `<basis>/cmd_result`          | Ergebnis jedes Befehls                                              |

Basis-Topic standardmäßig `radiowecker/<modell>`. Statusfelder und Topic-Aufbau entsprechen
der App *Device Info MQTT*. Mit Home-Assistant-Discovery (Standard: an) erscheinen u.a. ein
Schalter pro Wecker, „Nächster Wecker", Stopp-/Schlummer-Tasten, Radio- und Akku-Sensoren.
Das Passwort wird unverschlüsselt im privaten App-Speicher abgelegt (nicht im
Einstellungsexport und nicht in Android-Backups). Vollständige Beschreibung:
[`docs/mqtt.md`](docs/mqtt.md).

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
