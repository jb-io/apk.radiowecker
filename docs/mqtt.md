---
layout: default
title: Radiowecker - MQTT
lang: en
---

# MQTT

Radiowecker can connect to an MQTT broker (e.g. Mosquitto, the Home Assistant add-on or
HiveMQ). It publishes its alarms, alarm events and the state of the device, accepts commands
to configure, stop and snooze alarms and can register itself in Home Assistant via MQTT
discovery.

Enable it in *Settings → MQTT*. The client runs in the same low-priority foreground service as
the REST API (one shared notification, which also shows the connection state). It is started
again after a reboot and when the app is opened, and holds no wake lock.

| Setting                          | Default                          | Description |
|----------------------------------|----------------------------------|-------------|
| MQTT                             | off                              | Starts the client. |
| Host                             | –                                | Host name or IP address of the broker (no URL). |
| Port                             | `1883`                           | Usually `8883` with TLS. |
| TLS                              | off                              | Encrypted connection, the server certificate is checked against the system CAs. |
| Username / Password              | empty                            | Optional. |
| Client ID                        | `radiowecker-<model>-<random>`   | Generated once, must be unique on the broker. |
| Base topic                       | `radiowecker/<model>`            | Prefix of all topics, written as `<base>` below. |
| Publish interval (seconds)       | `300`                            | Periodic state publication in addition to the change triggers; `0` = only on changes, otherwise 30–86400. |
| Single value topics              | on                               | Additionally publish every state value on its own topic. |
| Charging recommendation limits   | `20` / `80`                      | See [Charging recommendation](#charging-recommendation). |
| MQTT discovery                   | on                               | Home Assistant discovery. |
| Discovery prefix                 | `homeassistant`                  | Discovery prefix configured in Home Assistant. |

On Android 17 and later the permission for *nearby devices* (local network access) is needed
to reach a broker in the local network. It is requested when MQTT is enabled or a local host
is saved.

The password is stored in plain text in the app's private storage (a separate file, so it is
not part of the settings export and excluded from Android backups and device transfer). Use
a dedicated broker user with access to the Radiowecker topics only.

The client uses MQTT 3.1.1, a clean session and a keep alive of 120 s. All messages are sent
with QoS 1. If the connection fails or is lost, it reconnects with an exponential backoff
(2 s, 4 s, … up to 5 min; immediately when a network becomes available; after rejected
credentials it waits 5 min). Changing the broker, credentials, client id or base topic
reconnects; other settings are applied while connected.

## Topics

The layout of `availability`, `state` and the single value topics is the same as in the
Device Info MQTT app, so both apps can be used side by side.

| Topic                              | Retained | Payload |
|------------------------------------|----------|---------|
| `<base>/availability`              | yes      | `online` / `offline` (last will) |
| `<base>/state`                     | yes      | Device and clock state (JSON, see below) |
| `<base>/<field>`                   | yes      | Single values of the state, e.g. `<base>/soc` → `80`, `<base>/charge_limits/lower` → `20` |
| `<base>/alarms`                    | yes      | All alarms (JSON array, same format as `GET /api/v1/alarms` of the [REST API](rest-api.md)) |
| `<base>/alarms/<id>`               | yes      | One alarm (JSON object); cleared when the alarm is deleted |
| `<base>/event`                     | no       | Alarm events (same JSON as the [webhooks](webhooks.md)) |
| `<base>/cmd/...`                   | –        | Commands, see below |
| `<base>/cmd_result`                | no       | Result of every command |

### State

```json
{
  "timestamp": "2026-12-07T06:30:00.123+01:00",
  "trigger": "alarm,display",
  "soc": 80,
  "display_on": true,
  "charging": true,
  "charge_status": "charging",
  "power_source": "usb",
  "usb_power": true,
  "uptime_s": 182,
  "uptime": "0d 00:03:02",
  "charge_recommended": false,
  "charge_limits": { "lower": 20, "upper": 80 },
  "temperature_c": 25.5,
  "voltage_mv": 4120,
  "radio_playing": true,
  "radio_station": "Radio Eins",
  "radio_title": "Artist - Title",
  "alarm_ringing": false,
  "ringing_alarm_id": null,
  "next_alarm": "2026-12-08T06:30:00+01:00",
  "next_alarm_id": 3,
  "app_version": "2.11.49"
}
```

| Field                | Description |
|----------------------|-------------|
| `trigger`            | Reasons for this message, comma separated: `connect`, `interval`, `alarm` (alarm event), `command`, `display` (screen on/off), `power` (power connected/disconnected), `radio` (radio started/stopped/title), `config`, `refresh`, `homeassistant` (Home Assistant restarted). |
| `soc`                | Battery level in %. |
| `charge_status`      | `charging`, `discharging`, `full`, `not_charging` or `unknown`. |
| `power_source`       | `usb`, `ac`, `wireless`, `dock`, `other` or `none`. |
| `charge_recommended` | See [Charging recommendation](#charging-recommendation). |
| `radio_playing`      | The radio is playing (radio mode; an alarm that plays a station is reported as `alarm_ringing`). |
| `radio_title`        | Stream title from the station's metadata, if any. |
| `next_alarm`         | Next time an alarm rings (ISO-8601 with offset), `null` if none is enabled. |

Missing values are `null` (`"null"` on the single value topics).

The state is published after connecting, on the triggers above (combined if they occur within
0.5 s) and periodically. Battery values are read from the system's last battery broadcast
when a message is built; there is no battery polling and no receiver for every battery
change. The periodic publication is best effort: while the device sleeps it is delayed.

### Charging recommendation

Ported from Device Info MQTT: for a device that is permanently docked, a smart plug can keep
the battery between two limits. `charge_recommended` becomes `true` at or below the lower
limit and `false` at or above the upper limit; in between the last value is kept
(hysteresis). Without a previous value it is `true` while the device is connected to power.
The value survives restarts.

## Commands

Commands are sent to `<base>/cmd/<command>`. They use the same validation and alarm backend
as the [REST API](rest-api.md). Messages with an empty payload and messages delivered as
retained (e.g. after a reconnect) are ignored, so do not publish commands with the retain flag:
a retained command is executed once and stays on the broker.

| Command               | Payload                                                       | REST API equivalent |
|-----------------------|---------------------------------------------------------------|---------------------|
| `alarms/create`       | Alarm JSON, e.g. `{"time":"06:30","days":["MO","FR"]}`         | `POST /alarms` |
| `alarms/<id>/set`     | Partial alarm JSON, e.g. `{"time":"07:00"}`, or `ON` / `OFF` (also `true`/`false`, `1`/`0`) to enable/disable | `PATCH /alarms/<id>` |
| `alarms/<id>/delete`  | any non-empty payload                                         | `DELETE /alarms/<id>` |
| `alarm/stop`          | any non-empty payload (e.g. `PRESS`)                          | `POST /alarms/active/stop` |
| `alarm/snooze`        | any non-empty payload                                         | `POST /alarms/active/snooze` |
| `refresh`             | any non-empty payload                                         | Publishes discovery, alarms and state again |

The fields of the alarm JSON are described in the REST API documentation
(`name`, `time` or `hour`/`minute`, `days`, `enabled`, `vibrate`, `radioStationIndex`,
`alarmSound`, `notBefore`). Payloads are limited to 16 KiB.

Every command is answered on `<base>/cmd_result` (not retained):

```json
{"command": "alarms/3/set", "ok": true, "status": 200, "response": { "id": 3, "time": "07:00", ... }}
{"command": "alarm/stop", "ok": false, "status": 409, "error": "No alarm is ringing"}
```

`status` is the HTTP status code the REST API would return.

Example with Mosquitto:

```bash
mosquitto_sub -h broker -t 'radiowecker/#' -v
mosquitto_pub -h broker -t radiowecker/pixel-7/cmd/alarms/create -m '{"time":"06:30","days":["MO","TU","WE","TH","FR"]}'
mosquitto_pub -h broker -t radiowecker/pixel-7/cmd/alarms/3/set -m OFF
mosquitto_pub -h broker -t radiowecker/pixel-7/cmd/alarm/snooze -m PRESS
```

## Home Assistant discovery

With *MQTT discovery* enabled, the app publishes retained configurations to
`<prefix>/<component>/<node id>/<object id>/config` (node id = client id with all characters
except `a-z A-Z 0-9 _ -` replaced by `_`). All entities belong to the device
"Radiowecker &lt;model&gt;" and use `<base>/availability`.

| Entity                                 | Type          | Notes |
|----------------------------------------|---------------|-------|
| Alarm &lt;time&gt; (&lt;name&gt;)      | switch        | One per alarm; enables/disables it, all alarm fields as attributes. Removed when the alarm is deleted. |
| Next alarm                             | sensor        | `device_class: timestamp` |
| Alarm ringing                          | binary_sensor | |
| Stop alarm, Snooze alarm               | button        | |
| Radio playing                          | binary_sensor | |
| Radio station, Radio title             | sensor        | |
| Battery                                | sensor        | % |
| Charging                               | binary_sensor | `battery_charging` |
| Charging recommended                   | binary_sensor | |
| Display                                | binary_sensor | Screen on/off |
| Power source, Battery temperature, Battery voltage, Uptime | sensor | Diagnostic |
| Refresh                                | button        | Diagnostic |

The app subscribes to `<prefix>/status` and publishes everything again when Home Assistant
sends `online`. Disabling discovery or changing the prefix removes the configurations from
the old prefix.

Example automation: switch a smart plug with the charging recommendation.

```yaml
automation:
  - alias: Radiowecker charging
    trigger:
      - platform: state
        entity_id: binary_sensor.radiowecker_pixel_7_charging_recommended
    action:
      - service: "switch.turn_{{ 'on' if trigger.to_state.state == 'on' else 'off' }}"
        target:
          entity_id: switch.charger_plug
```

## Notes

- Messages are only sent while connected; alarm events that occur while the connection is
  down are not delivered later (the retained state and alarm list are published again after
  reconnecting).
- When the base topic is changed, the retained messages below the old base topic are not
  removed. When the client id is changed or MQTT is disabled, the discovery configurations
  stay on the broker; remove the device in Home Assistant if it is no longer needed.
- Base topic and discovery prefix must not contain `+` or `#` and must not start with `$`;
  the client id must not contain spaces, `+` or `#`.
- MQTT never delays or blocks an alarm: all work runs on a background thread and errors are
  only logged.
