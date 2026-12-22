# SYNWAVE-WATCH-ANDROID architecture

The Wear OS application for alerts and a short status summary on the wrist.

It only shows alerts, summaries and acknowledgements. Frequency, power, users and firmware are never changed from the watch.

Flow: Watch (Wear OS) -> SYNWAVE-SERVER (HTTPS, read only).

## Today

A Kotlin core (address, pinned certificate, sign-in, reading, sealed token, alert inbox) with its tests, and the screens of the watch. Tried only against test doubles and a local test server: not against an installed server, not on a watch.

## Connecting to the server

The watch signs in by itself over the network it is on; the phone application cannot hand a session over yet.

1. Type the address of the machine: `host` or `host:port`, HTTPS only. Without a port it is 8471, the one of an installation.
2. The watch shows the SHA-256 fingerprint of the certificate and sends nothing else. Compare it with the one the installer printed (or `openssl x509 -noout -fingerprint -sha256 -in <certificate>`) and accept only if it is the same. From then on only that certificate is accepted; after a new certificate, choose the server again.
3. Sign in with a user and password, plus the one-time code when the account has a second factor. With the user left empty, the second field takes an access token of the security file of the server (a role that only reads is enough).

A session lasts what the server says (12 hours unless changed) and ends when the server restarts.

Only the address, the fingerprint and the token are stored. The token is encrypted with a key of the Android Keystore and tied to that address and certificate; the password and the code are never stored, and the application is left out of backups.

## What it shows

The health of the system, the state of a request to mute, and the active alarms, the gravest first. Besides signing in and out, every request is a read: no order is sent. It reads when it is opened and when Refresh is pressed.

![Architecture](../images/architecture.svg)
