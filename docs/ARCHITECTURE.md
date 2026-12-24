# SYNWAVE-WATCH-ANDROID architecture

The Wear OS application for alerts and a short status summary on the wrist.

It shows alerts and summaries, acknowledges alarms and can stop the transmission. It cannot arm or go on air, and frequency, power, users and firmware are never changed from the watch.

Flow: Watch (Wear OS) -> SYNWAVE-WATCH-ANDROID (alerts and summary) -> SYNWAVE-SERVER (public API over HTTPS).

## Connecting to the server

The watch can sign in by itself over the network it is on, or take the session of the phone application (below).

1. Type the address of the machine: `host` or `host:port`, HTTPS only. Without a port it is 8471, the one of an installation.
2. The watch shows the SHA-256 fingerprint of the certificate and sends nothing else. Compare it with the one the installer printed (or `openssl x509 -noout -fingerprint -sha256 -in <certificate>`) and accept only if it is the same. From then on only that certificate is accepted; after a new certificate, choose the server again.
3. Sign in with a user and password, plus the one-time code when the account has a second factor. With the user left empty, the second field takes an access token of the security file of the server (a role that only reads is enough, but it cannot stop).

A session lasts what the server says (12 hours unless changed) and ends when the server restarts.

Only the address, the fingerprint and the token are stored. The token is encrypted with a key of the Android Keystore and tied to that address and certificate; the password and the code are never stored, and the application is left out of backups.

## Session from the phone

SYNWAVE-ANDROID can hand its session over once the person confirms it there: address, certificate fingerprint and session token, never a password. The watch keeps the token encrypted with its Keystore like one of its own, and replaces whatever server it had. It erases all three when the phone signs out. Signing out on the watch only forgets the session there, because it is the same one the phone is using.

| Data Layer | Content |
|---|---|
| request `/synwave/session` | `v`, `address`, `fingerprint`, `token`, `issued`; answered with one byte, 1 when kept |
| data item `/synwave/session-revoked` | `at`, no secret |
| capability `synwave_watch` | how the phone finds the watch |

Both applications have the identifier `es.electrohobby3d.synwave`, and the Data Layer also requires them to be signed with the same key. No release key is configured: a debug build is signed with the debug key of the computer that builds it, so the phone and watch packages must come from the same computer (or be signed afterwards with one key). The packages of two separate GitHub Actions runs have different keys and do not find each other. Both devices need Google Play services.

Tried only with unit tests and a build: not with a real phone and watch.

## What it shows

The health of the system, the transmitter state, the RF condition, the time reference, the local only lock, the state of a request to mute and the active alarms: those nobody has acknowledged first, then the gravest, then the newest. A value the server does not give is shown as unknown. Data of the simulator is marked as such.

| Request | When |
|---|---|
| `GET /api/v1/system`, `/api/v1/alarms`, `/api/v1/me` | each reading |
| `POST /api/v1/alarms/{id}/acknowledge` | the person presses the button, offered only when `/api/v1/me` lists `acknowledge` |
| `POST /api/v1/transmitter/stop` | the person presses STOP and confirms; offered unless `/api/v1/me` lists no `inhibit` |
| `POST /api/auth/login`, `/api/auth/logout` | signing in and out |

There is no request that arms, goes on air, changes the configuration or clears a fault. The time of a command is taken from the clock of the server, as read last.

## Stopping

The button stays at hand while the server does not answer. The order is sent once and never again on its own. The screen says how it goes:

| Shown | Meaning |
|---|---|
| requested | sent, waiting for the unit to confirm |
| confirmed | a reading shows the request to mute confirmed and the RF muted |
| not confirmed | no answer, or the reading does not say it: RF may not be off |
| rejected | the server did not take the order (role, session) |

## Offline and ended session

A server that does not answer leaves no figure on the screen: only the time of the last answer. The watch keeps asking, less often each time (15, 30, 60, then 120 s). An ended session (401) erases the token and everything read, and asks to sign in again.

## Alerts and battery

| Situation | What happens |
|---|---|
| Screen in front | a reading every 15 s; a new alarm vibrates, longer for ERROR and CRITICAL |
| Application closed, alerts switched on (off by default) | one check about every 15 minutes (the shortest period of WorkManager; Android delays it further while the watch sleeps), with a notification for each new alarm |
| Four checks in a row without an answer | one notification: the alarms are not being checked |
| The session ends | one notification, and the checks stop |

No screen lock is held and there is no permanent connection. This is a help, not a safety alarm: an alarm may arrive many minutes late.

## Watch face

A short text complication shows the number of active alarms of the last reading, or `?` when that reading is older than 30 minutes or there is none. With the alerts off it is only current while the application has been open recently. There is no tile.

## Today

The watch connects to a SYNWAVE-SERVER over HTTPS with a pinned certificate, by signing in itself or with the session of the phone app, and shows the live state (transmitter, RF condition, time reference, local only lock) and the active alarms. It can acknowledge an alarm and, after a confirmation, stop the transmission when the role allows, vibrates on a new one, can check in the background (off by default) and has a watch face complication. Nothing on it arms, goes on air or changes the configuration or faults. Kotlin core with tests, eight languages. Tried only against test doubles and a local test server: not against an installed server and not on a real watch.

![Architecture](../images/architecture.svg)
