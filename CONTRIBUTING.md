# Contributing

Issues and pull requests are welcome.

## Setup
Requires JDK 17+ and Android SDK 35 (minSdk 26, targetSdk 35).

```bash
./gradlew --no-daemon testDebugUnitTest assembleDebug
```

## Notes
- Keep PRs small and focused, and include tests when changing logic or security checks.
- No ads, trackers, analytics, or external storage permissions.
- Keep networking HTTPS-only and keep Private Hub / Vault data out of logs and the Wi-Fi server.
- Do not commit keystores, `local.properties`, API keys, or copyrighted comic pages.
- For security issues, see [SECURITY.md](SECURITY.md).

Contributions are licensed under [GPL-3.0](LICENSE).
