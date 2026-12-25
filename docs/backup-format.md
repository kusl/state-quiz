# Backup format

Version 1. Both kinds hold the same data and can be imported into any later version of State Quiz.

Every event has a UUIDv7 `id` and its time `at` in UTC with milliseconds. The two must agree. Places are Census codes: `TX` for a state or territory, `4805000` for a city. An import adds events whose `id` is not there yet and ignores the rest. A file with any invalid event is rejected as a whole.

## JSON

```json
{
  "format": "state-quiz-backup",
  "formatVersion": 1,
  "exportId": "01a0f4c2-c400-7000-8000-000000000001",
  "exportedAt": "2026-10-01T00:00:00.000Z",
  "appVersion": "2026.10.01.0000",
  "answers": [],
  "swipes": [],
  "matches": []
}
```

| List | Fields besides `id`, `at` and `context` |
| --- | --- |
| `answers` | `pool`, `topic`, `difficulty`, `separation`, `first`, `second`, `chosen`, `correct`, `isCorrect`, `responseMillis` |
| `swipes` | `place`, `liked` |
| `matches` | `winner`, `loser` |

`context` is left out when nothing was recorded. Otherwise it has:

- `location`: `status`, and when captured `latitude`, `longitude`, `accuracyMeters`, `altitudeMeters`, `speedMetersPerSecond`, `bearingDegrees`, `fixedAt`, `provider`
- `sensors`: a list with `sensor`, `status`, and when captured `values` and `accuracy`
- `battery`: `status`, and when captured `percent` and `charging`

`status` is `Captured`, `PermissionDenied`, `ServicesDisabled`, `Unavailable`, `Timeout` or `Error`.

| Sensor | Values |
| --- | --- |
| `Accelerometer` | x, y, z in m/s² |
| `Gyroscope` | x, y, z in rad/s |
| `Magnetometer` | x, y, z in µT |
| `Light` | lx |
| `RotationVector` | x, y, z, w |
| `Orientation` | azimuth, pitch, roll in degrees |
| `Pressure` | hPa |
| `StepCounter` | steps since the phone started |
| `AmbientTemperature` | °C |
| `RelativeHumidity` | % |

## SQLite

The tables `answers`, `swipes` and `matches` have the same fields. `responseMillis` is `response_millis`, `liked` is 0 or 1, `isCorrect` is left out because it follows from `chosen` and `correct`, and `context` is the same JSON as text. The table `meta` has `name` and `value` rows for `format`, `format_version`, `export_id`, `exported_at` and `app_version`.
