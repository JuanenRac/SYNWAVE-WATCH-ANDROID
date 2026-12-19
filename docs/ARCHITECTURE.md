# SYNWAVE-WATCH-ANDROID architecture

The Wear OS application for alerts and a short status summary on the wrist.

It only shows alerts, summaries and acknowledgements. Frequency, power, users and firmware are never changed from the watch.

Flow: Watch (Wear OS) -> SYNWAVE-WATCH-ANDROID (alerts and summary) -> Phone or server (link to be decided).

## Today

A Kotlin core with the alert inbox and its tests, and a Wear OS screen that only says there is no link. No phone or server link yet.

![Architecture](../images/architecture.svg)
