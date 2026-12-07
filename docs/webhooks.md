---
layout: default
title: Radiowecker - Webhooks
lang: en
---

# Webhooks

Radiowecker can call a URL whenever something happens to an alarm, e.g. to trigger a
Home Assistant automation or a Node-RED flow.

Configure it in *Settings → Webhooks*: enable webhooks, choose the HTTP method and enter a URL
per event type. An empty URL disables the event. Only `http://` and `https://` URLs are
accepted. "Send test event" sends one test event (`"test": true`) to every configured URL.

## Events

| `event`         | When                                                                                      |
|-----------------|-------------------------------------------------------------------------------------------|
| `alarm_changed` | An alarm was created, modified, enabled/disabled, skipped or deleted (see `change`).       |
| `alarm_started` | An alarm starts ringing (alarm tone or radio).                                            |
| `alarm_stopped` | A ringing alarm was stopped by the user (also via the radio notification, a media stop button or unplugged headphones). |
| `alarm_snoozed` | A ringing alarm was snoozed by the user, or automatically after the ring timeout (`autoSnooze: true`). |
| `alarm_expired` | A ringing alarm ended without user interaction: the last auto-snooze cycle was reached, or a radio alarm stopped after its 2 hour limit. |

Notes:

- Each ringing alarm reports at most one of `alarm_stopped`, `alarm_snoozed` or
  `alarm_expired`.
- A snooze creates a temporary one-time alarm, which additionally triggers
  `alarm_changed` with `change: "created"`.
- When a one-time alarm fires, it is removed from the alarm list without an
  `alarm_changed` event.

## HTTP POST (default)

`Content-Type: application/json; charset=utf-8`

```json
{
  "event": "alarm_changed",
  "timestamp": "2026-12-07T06:30:00.123+01:00",
  "timestampMillis": 1796621400123,
  "test": false,
  "change": "updated",
  "alarm": {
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
    "radioStationName": "Radio One",
    "autoSnoozeCount": 0,
    "nextAlarm": "2026-12-08T06:30:00+01:00",
    "nextAlarmMillis": 1796707800000
  }
}
```

| Field               | Description                                                                         |
|---------------------|-------------------------------------------------------------------------------------|
| `event`             | Event type, see above.                                                              |
| `timestamp`         | Time of the event, ISO 8601 with the device's UTC offset.                           |
| `timestampMillis`   | Time of the event in milliseconds since the epoch.                                  |
| `test`              | `true` for events sent by "Send test event".                                        |
| `change`            | Only `alarm_changed`: `created`, `updated` or `deleted`.                            |
| `autoSnooze`        | Only `alarm_snoozed`: `true` if snoozed automatically after the ring timeout.       |
| `alarm`             | The affected alarm. Omitted if unknown.                                             |
| `alarm.id`          | Database id of the alarm, `-1` if unknown.                                          |
| `alarm.name`        | Alarm name, may be `null`.                                                          |
| `alarm.time`        | Alarm time `HH:mm` (24 h), also as `hour`, `minute`, `second`.                      |
| `alarm.enabled`     | Whether the alarm is active.                                                        |
| `alarm.recurring`   | Whether the alarm repeats on `days` (`MONDAY` … `SUNDAY`, empty if one-time).       |
| `alarm.vibrate`     | Whether the alarm vibrates.                                                         |
| `alarm.radioStationIndex` | Favorite radio station slot (0-based), `-1` for the alarm tone.               |
| `alarm.radioStationName`  | Name of that radio station or `null`.                                         |
| `alarm.autoSnoozeCount`   | Number of automatic snoozes so far.                                           |
| `alarm.nextAlarm`   | Only `alarm_changed` for enabled alarms: next ring time (also `nextAlarmMillis`).   |

New fields may be added in future versions; receivers should ignore unknown fields.

## HTTP GET

The URL is called with these query parameters appended (existing parameters are kept):

`event`, `timestamp`, `test` (only if `true`), `change`, `autoSnooze`, `alarmId`, `alarmName`,
`alarmTime`, `alarmEnabled`, `alarmDays` (comma separated, only for recurring alarms),
`radioStation`.

Example:

```
http://nodered.local:1880/alarm?event=alarm_started&timestamp=2026-12-07T06%3A30%3A00%2B01%3A00&alarmId=3&alarmName=Work&alarmTime=06%3A30&alarmEnabled=true&alarmDays=MONDAY%2CTUESDAY
```

## Delivery

- Webhooks are sent in the background ("fire and forget"); they never delay or block the alarm.
- Timeout 5 seconds, 1 retry on timeout, no caching, no persistent queue: events that
  cannot be delivered (e.g. no network) are dropped.
- Any 2xx response counts as success.
- Plain `http://` is allowed, e.g. for targets in the local network. On Android 17+ local
  targets need the "local network" permission, which is requested when a local URL is saved.
