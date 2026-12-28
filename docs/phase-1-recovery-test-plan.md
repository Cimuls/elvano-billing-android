# Phase 1 — Recovery verification

## Automated coverage

`SessionRepositoryRecoveryTest` recreates the TV repository/service object while retaining the same DAO instance (the Room-persisted state boundary). It verifies that RUNNING and PAUSED sessions, session IDs, revisions, and paused remaining time survive process recreation.

The TV boot path is expected to start `BillingOverlayService` after `BOOT_COMPLETED`; the service opens the Room-backed repository, restores the current session, and advertises the WebSocket host. The Admin reconnect path authenticates, requests a fresh snapshot, and treats the TV snapshot as authoritative.

## Required physical power-cycle test

CI cannot power-cycle the venue's Android TV or phone. Run this test on the actual devices before merging/releasing:

1. Start a timed session on one TV and verify its remaining time on Admin.
2. Pause a second session and record its remaining time.
3. Force-stop/reboot Admin and TV as close together as possible (preferably remove TV power while restarting the phone).
4. Wait for TV boot service and NSD advertisement; do not manually start the TV app.
5. Unlock Admin. Confirm the six units reconnect and each TV completes challenge-based pairing.
6. Confirm RUNNING sessions continue from the persisted end timestamp, PAUSED sessions retain their paused duration, and expired sessions become TIME_UP rather than restarting.
7. Issue START, ADD_TIME, SUB_TIME, PAUSE, RESUME, REDUCE_TIME, and STOP once each. Re-send an identical request ID after reconnect and verify it is acknowledged as duplicate without changing the Room revision.
8. Repeat with Wi-Fi temporarily unavailable during boot, then restore Wi-Fi and verify automatic reconnect + authoritative snapshot recovery.

## Security boundary

The new HMAC proof authenticates both Admin commands and TV responses, and prevents replay of captured packets across a new socket challenge. It does not encrypt WebSocket payloads. The initial first-time pairing transfers the shared token once over the LAN, but is only sent after the cashier explicitly scans the physical TV setup QR and the TV setup screen is visible. Production-grade confidentiality still requires a separately provisioned TLS/WSS certificate and pinning strategy.
