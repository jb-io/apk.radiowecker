---
layout: default
title: Radiowecker - REST API
lang: en
---

# REST API

Radiowecker can serve a small HTTP/JSON API in the local network, so that alarms can be read
and configured by other devices, e.g. Home Assistant, Node-RED or a shell script.

Enable it in *Settings → REST API*. The screen shows the addresses under which the API is
reachable (e.g. `http://192.168.1.5:8080/api/v1`); they are also shown in the notification of
the background service.

| Setting            | Default | Description                                                    |
|--------------------|---------|----------------------------------------------------------------|
| Enable REST API    | off     | Starts the server in a permanent foreground service.           |
| Port               | `8080`  | TCP port, 1024–65535.                                          |
| Local network only | on      | Rejects clients outside the local network (see Security).      |

While the API is enabled, a low-priority notification is shown. The server is started again
after a reboot and when the app is opened. The service holds no wake lock.

On Android 17 and later the app needs the permission for *nearby devices* (local network
access) to accept connections from other devices. It is requested when the API is enabled.
Without it, only the device itself (`localhost`) can connect.

## Security

**There is no authentication.** Everybody who can reach the port can read and change alarms.
Only enable the API in trusted networks.

As a safety net (not a replacement for authentication):

- *Local network only* (default) rejects clients that do not have a loopback, private
  (`10/8`, `172.16/12`, `192.168/16`), link-local, CGNAT (`100.64/10`, e.g. Tailscale) or
  unique local IPv6 address, and requests whose `Host` header is not a local address or
  host name. The latter blocks DNS rebinding attacks from web pages.
- Requests that change something (`POST`, `PUT`, `PATCH`) must have the header
  `Content-Type: application/json`. Browsers cannot send such requests to another origin
  without a CORS preflight, which the server does not support. Thus web pages you visit
  cannot change your alarms. `DELETE` is protected by the same mechanism.
- Requests are limited to 64 KiB (headers and body), a request must arrive within 30 s
  (10 s without data) and at most 4 requests are processed in parallel. Every connection
  serves exactly one request.

## Conventions

- Base path: `/api/v1`. All bodies are JSON in UTF-8.
- Timestamps are ISO-8601 with offset in the device's time zone, e.g.
  `2026-12-07T06:30:00+01:00`; `...Millis` fields are milliseconds since the epoch.
- Errors are returned as `{"error": "<message>"}`:

| Status | Meaning                                                                           |
|--------|-----------------------------------------------------------------------------------|
| 400    | Malformed request, malformed JSON or invalid field value                          |
| 403    | Client or `Host` not allowed (*Local network only*)                              |
| 404    | Unknown path or alarm                                                             |
| 405    | Method not allowed for this path (see the `Allow` header)                         |
| 408    | The request was not received completely within 10 s                              |
| 409    | `stop`/`snooze` without a ringing alarm                                           |
| 501    | Chunked request bodies are not supported, send `Content-Length`                   |
| 413    | Request larger than 64 KiB                                                        |
| 415    | `POST`/`PUT`/`PATCH` without `Content-Type: application/json`                     |
| 431    | Request headers too large                                                         |
| 500    | Internal error                                                                    |
| 503    | Server busy                                                                       |

## Endpoints

| Method   | Path                              | Description                                  |
|----------|-----------------------------------|----------------------------------------------|
| `GET`    | `/api/v1/status`                  | App version, ringing alarm, next alarm       |
| `GET`    | `/api/v1/radio-stations`          | Favorite radio stations (for `radioStationIndex`) |
| `GET`    | `/api/v1/alarms`                  | List all alarms                              |
| `POST`   | `/api/v1/alarms`                  | Create an alarm → `201` + `Location` header  |
| `GET`    | `/api/v1/alarms/{id}`             | Get one alarm                                |
| `PUT`    | `/api/v1/alarms/{id}`             | Replace an alarm                             |
| `PATCH`  | `/api/v1/alarms/{id}`             | Change some fields of an alarm               |
| `DELETE` | `/api/v1/alarms/{id}`             | Delete an alarm → `204`                      |
| `POST`   | `/api/v1/alarms/active/stop`      | Stop the ringing alarm → `202`               |
| `POST`   | `/api/v1/alarms/active/snooze`    | Snooze the ringing alarm → `202`             |

Changes made via the API take the same path as changes in the app: the alarm is
(re)scheduled, widgets and the alarm screen are updated and the webhook `alarm_changed` is
sent. `stop` and `snooze` behave exactly like the buttons of the alarm notification.

## Alarm object

```json
{
  "id": 3,
  "name": "Work",
  "time": "06:30",
  "hour": 6,
  "minute": 30,
  "second": 0,
  "enabled": true,
  "recurring": true,
  "days": ["MONDAY", "TUESDAY", "WEDNESDAY", "THURSDAY", "FRIDAY"],
  "vibrate": false,
  "radioStationIndex": 1,
  "radioStationName": "Radio Eins",
  "autoSnoozeCount": 0,
  "nextAlarm": "2026-12-08T06:30:00+01:00",
  "nextAlarmMillis": 1796707800000,
  "alarmSound": "content://media/internal/audio/media/42",
  "notBefore": null
}
```

The format is the same as the `alarm` object of the [webhooks](webhooks.md), plus
`alarmSound` and `notBefore`.

| Field               | Type            | Writable | Description |
|---------------------|-----------------|----------|-------------|
| `id`                | number          | no       | Alarm id |
| `name`              | string \| null  | yes      | Label, max. 100 characters |
| `hour`, `minute`    | number          | yes      | 0–23, 0–59 |
| `time`              | string          | yes      | `"HH:MM"`, alternative to `hour`/`minute` (must not contradict them) |
| `second`            | number          | no       | Only non-zero for snooze alarms |
| `enabled`           | boolean         | yes      | Alarm active |
| `days`              | array \| null   | yes      | Week days for recurring alarms. Accepts `MO TU WE TH FR SA SU` or `MONDAY`…`SUNDAY` (case-insensitive). Empty or `null` = one-time alarm. Output uses full names. |
| `recurring`         | boolean         | no       | `days` is not empty |
| `vibrate`           | boolean         | yes      | Vibrate while ringing |
| `radioStationIndex` | number \| null  | yes      | Index of a favorite station (see `/radio-stations`), `-1` or `null` = alarm tone |
| `radioStationName`  | string \| null  | no       | Name of the station |
| `alarmSound`        | string \| null  | yes      | Alarm tone URI (`content://`, `android.resource://` or `file://`), `null` = default tone. Also used as fallback when the radio station cannot be played. |
| `notBefore`         | string \| null  | yes      | The alarm does not ring before this point in time ("starts from" date in the app; also set when an alarm is skipped). Write a date (`"2026-12-24"`, midnight in the device's time zone) or a date-time with offset. Only returned while in the future. |
| `autoSnoozeCount`   | number          | no       | Auto-snooze cycles so far (snooze alarms only) |
| `nextAlarm`, `nextAlarmMillis` | string \| null, number \| null | no | Next time the alarm rings, `null` if disabled |

Read-only fields are ignored in requests, so a `GET` response can be modified and sent back
with `PUT`. Unknown fields are rejected with `400` to catch typos.

Global alarm settings such as snooze duration and auto-snooze are not part of the API.

### Create (`POST`) and replace (`PUT`)

`hour` and `minute` (or `time`) are required. Omitted fields get the defaults the app uses for
new alarms: `name` = "Alarm" (translated), `enabled` = `true`, `days` = one-time,
`vibrate` = `false`, `radioStationIndex` and `alarmSound` = the defaults from the alarm
settings, `notBefore` = none. `PUT` replaces the whole alarm the same way.

### Partial update (`PATCH`)

Only the given fields are changed, e.g. `{"enabled": false}`.

## Examples

```bash
API=http://192.168.1.5:8080/api/v1

# status and next alarm
curl $API/status

# list alarms
curl $API/alarms

# create a weekday alarm at 06:30 with the second favorite station
curl -X POST $API/alarms -H 'Content-Type: application/json' \
     -d '{"name":"Work","time":"06:30","days":["MO","TU","WE","TH","FR"],"radioStationIndex":1}'

# disable alarm 3
curl -X PATCH $API/alarms/3 -H 'Content-Type: application/json' -d '{"enabled":false}'

# skip alarm 3 until Christmas
curl -X PATCH $API/alarms/3 -H 'Content-Type: application/json' -d '{"notBefore":"2026-12-24"}'

# delete alarm 3
curl -X DELETE $API/alarms/3

# snooze or stop the ringing alarm
curl -X POST $API/alarms/active/snooze -H 'Content-Type: application/json'
curl -X POST $API/alarms/active/stop -H 'Content-Type: application/json'
```

`GET /api/v1/status`:

```json
{
  "app": "Radiowecker",
  "version": "2.11.49",
  "versionCode": 371,
  "apiVersion": 1,
  "time": "2026-12-07T22:15:03.512+01:00",
  "timeMillis": 1796678103512,
  "alarmRinging": false,
  "ringingAlarm": null,
  "nextAlarm": { "id": 3, "name": "Work", "time": "06:30", "...": "..." }
}
```

`GET /api/v1/radio-stations` (only configured favorites):

```json
[
  {"index": 0, "name": "Deutschlandfunk", "countryCode": "DE"},
  {"index": 1, "name": "Radio Eins", "countryCode": "DE"}
]
```

Validation error:

```json
{"error": "hour must be an integer between 0 and 23"}
```

## Home Assistant

```yaml
rest_command:
  radiowecker_disable_alarm:
    url: "http://192.168.1.5:8080/api/v1/alarms/{{ id }}"
    method: patch
    content_type: "application/json"
    payload: '{"enabled": false}'

sensor:
  - platform: rest
    name: Radiowecker next alarm
    resource: http://192.168.1.5:8080/api/v1/status
    value_template: "{{ value_json.nextAlarm.nextAlarm if value_json.nextAlarm else 'none' }}"
```

Combine it with the [webhooks](webhooks.md) to be notified about changes instead of polling.
