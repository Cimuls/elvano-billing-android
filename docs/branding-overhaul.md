# Elvano Station Branding Overhaul

This branch introduces the first implementation slice of the visual asset system.

## Current scope
- Centralized image slot registry.
- Private persistent storage under `filesDir/custom_assets/`.
- Metadata-only SharedPreferences persistence.
- Android system photo picker via Activity Result API.
- WebP resize/compression (max dimension 1600 px).
- Per-slot FIT/CROP metadata and background opacity.
- Missing/corrupt asset metadata falls back to the app's built-in placeholder.
- Dedicated native Views Branding Studio screen.

## Integration notes
The current legacy TV branding transport still uses its existing Base64 fields in `TvDisplayConfig`. Do not remove or rename those fields until the versioned asset-sync protocol is implemented and tested against TV clients. This keeps the existing billing and TV compatibility intact.

## Remaining work
- Connect every rendering surface to `CustomImageManager`.
- Add versioned chunked asset transfer to TV clients (avoid large JSON/WebSocket messages).
- Add ZIP import/export and optional crop editor.
- Add true asset previews/fallback mapping for each packaged Elvano image.
- Run both Gradle builds and device regression tests.
