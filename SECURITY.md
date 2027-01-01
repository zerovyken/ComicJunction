# Security Policy

## Official Release Verification

All official ComicJunction APKs are signed with the same release certificate so updates install in place and Android enforces signer continuity:

- **Signer DN:** `CN=ComicJunction, OU=App, O=ComicJunction, L=Mumbai, ST=MH, C=IN`
- **Certificate SHA-256:** `c87c1d42add98fa335de87b8715a144546656c6544d5cb3fd34d5c9622f5dbe2`

Always verify downloaded APKs with the `.sha256` sidecar file attached to each GitHub Release. The built-in self-updater verifies SHA-256 checksums and package ID (`com.comicjunction.app`) automatically and blocks installation on any mismatch.

## Security Design Highlights

- **HTTPS-only networking** enforced via `app/src/main/res/xml/network_security_config.xml`
- **Self-updater host allowlist** restricted to HTTPS on `github.com`, `raw.githubusercontent.com`, `objects.githubusercontent.com`, and `release-assets.githubusercontent.com`
- **Strict FileProvider scoping** limited solely to `cacheDir/app_updates/`
- **Local Web Server hardening:** salted SHA-256 password check (PBKDF2 for new passwords), 24-hour session expiry with instant revocation on password change, anti-SSRF private/loopback IP blocking, manual redirect hop checks, and no Private Hub data exposed
- **No external storage permissions** and no destructive database migration fallbacks
- **Release signing protection:** Gradle refuses to fall back to debug signing keys

## Reporting a Vulnerability

Please report security issues privately using GitHub Security Advisories or by opening a minimal issue asking for private contact without posting exploit details or secrets publicly.
