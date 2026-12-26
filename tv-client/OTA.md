# Elvano TV Client OTA

## Flow
1. Admin sends an authenticated `OTA_UPDATE` command through the existing direct Admin to TV WebSocket connection on port 8080.
2. Admin targets units it currently considers online and idle. The TV independently checks Room before manifest access, before and after download, and before opening the installer. Only a missing session or `IDLE` session is eligible; RUNNING, PAUSED, and EXPIRED are rejected.
3. TV downloads a GitHub HTTPS manifest and APK, validates allowed HTTPS hosts and redirects, enforces a 100 MB APK limit, and verifies SHA-256.
4. Android package installer opens on the TV and requires operator confirmation. No silent installation is attempted.
5. Progress is sent back as authenticated `OTA_STATUS` messages.

## Manifest
Admin points to:
`https://github.com/Cimuls/elvano-billing-android/releases/download/tv-client-latest/tv-client-release.json`

```json
{
  "versionCode": 2,
  "versionName": "1.1.0",
  "apkUrl": "https://github.com/Cimuls/elvano-billing-android/releases/download/tv-client-latest/Elvano-TV-Client.apk",
  "sha256": "64-character-lowercase-sha256"
}
```

Both assets must be published under the `tv-client-latest` release tag. APK redirects are limited to GitHub release-asset hosts.

## Signing continuity - mandatory before first deployment
Android only accepts an in-place update when the new APK is signed by the same certificate as the installed TV Client. Identify the certificate currently installed on every TV and use the matching persistent release keystore. Store credentials in GitHub Actions secrets; never commit the keystore or passwords. If the original signing key cannot be recovered, plan a one-time uninstall/reinstall on each TV and back up pairing/configuration data first.

This port does not publish an APK or alter signing configuration. OTA rollout remains blocked until signing continuity is confirmed.

## Safety
- Room session state is authoritative; Admin cached idle state is not sufficient.
- SHA-256 is checked before installer launch.
- APK size is capped at 100 MB and URLs/redirects must use allowlisted HTTPS hosts.
- Installation always requires on-TV confirmation.
