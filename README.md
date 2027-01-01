# ComicJunction

A **2.28 MB** Android reader for manhwa, manga, and webcomics. No ads, no trackers.

![Version](https://img.shields.io/badge/version-v3.0.0-7C5CFF)
![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84)
![License](https://img.shields.io/badge/license-GPL--3.0-blue)

**[Download Latest APK](https://github.com/zerovyken/ComicJunction/releases/latest)** · **[Website](https://zerovyken.github.io/ComicJunction/)** · **[What's New](changelogs/v3.0.0.md)** · **[Security](SECURITY.md)**

---

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/library.jpg" width="200" alt="Library" /><br/><sub><b>Library</b></sub></td>
    <td align="center"><img src="docs/screenshots/reader.jpg" width="200" alt="Panel Mode Reader" /><br/><sub><b>Panel Reader</b></sub></td>
    <td align="center"><img src="docs/screenshots/download-manager.jpg" width="200" alt="Download Manager" /><br/><sub><b>Download Manager</b></sub></td>
    <td align="center"><img src="docs/screenshots/settings-hub.jpg" width="200" alt="Settings" /><br/><sub><b>Settings</b></sub></td>
  </tr>
</table>

<details>
<summary>More screenshots &amp; VirusTotal scan</summary>
<br/>
<table>
  <tr>
    <td align="center"><img src="docs/screenshots/save-offline.jpg" width="200" alt="Save Offline" /><br/><sub><b>Save Offline</b></sub></td>
    <td align="center"><img src="docs/screenshots/offline-library.jpg" width="200" alt="Offline Library" /><br/><sub><b>Offline Library</b></sub></td>
    <td align="center"><img src="docs/screenshots/add-series.jpg" width="200" alt="Add Series" /><br/><sub><b>Add Series</b></sub></td>
    <td align="center"><img src="docs/screenshots/about-updates.jpg" width="200" alt="About and Updates" /><br/><sub><b>About &amp; Updates</b></sub></td>
  </tr>
</table>
<p align="center">
  <img src="docs/screenshots/virustotal.jpg" width="420" alt="VirusTotal 0 of 68 scan" /><br/>
  <sub><b>VirusTotal:</b> 0 / 68 security vendors flagged <code>ComicJunction-v3.0.0-release.apk</code> (<a href="https://www.virustotal.com/gui/file/46247121b9b3ba5add651bb5b775e305da9c56d4540c223034da49478099bf2e">live report</a>).</sub>
</p>
</details>

<sub>Screenshots feature <i>Pepper&amp;Carrot</i> and <i>Mini Fantasy Theatre</i> by <a href="https://www.peppercarrot.com/">David Revoy</a> (CC-BY 4.0 / CC-BY-SA 4.0).</sub>

## Features

- **Ad-Free Reading:** Native Panel Mode and WebView with AdBlock, Night Mode, AMOLED Black, Auto-Scroll, and Volume Key Navigation.
- **Offline Downloads:** Background chapter queue with quality presets and persistent progress.
- **Comic Lists (`CList`):** Group series into custom Comic Lists (CLists) with your own tags.
- **Discover & Sync:** Browse MangaDex, AniList, and MangaUpdates, find covers online, and check your reading list for new chapters.
- **Wi-Fi Web Reader:** Read your library and saved chapters from a PC or tablet on local Wi-Fi.
- **Private Hub:** Encrypted locally; downloads stay in RAM and clear on lock.
  - Default unlock on Library: **Long-press Logo → Filter: Completed → Filter: Reading** within 5 seconds.
- **Backups & Updates:** Export or restore your library and settings. Built-in updates with SHA-256 verification.

## Install

1. Download `ComicJunction-v3.0.0-release.apk` (2.28 MB) from [Releases](https://github.com/zerovyken/ComicJunction/releases/latest).
2. Open on Android 8.0+. Updates install over older builds without losing your library.
3. Toggle checks in **Settings → About & Updates**.

## Build from Source

Requires **JDK 17+** and **Android SDK 35**.

```bash
./gradlew testDebugUnitTest assembleDebug
```

For signed release builds, add `keystore/keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`) and run `./gradlew assembleRelease`.

## Disclaimer

ComicJunction is a reader and tracker app. It does not host or distribute comics.

## License

[GNU General Public License v3.0](LICENSE)
