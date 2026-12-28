<p align="center">
  <img src="./images/No-bg.png" alt="Nullstrap" width="900">
</p>

> [!CAUTION]
> The only official place to download Nullstrap is this GitHub repository. Any other websites offering downloads or claiming to be us are not controlled by us.

<div align="center">

# Nullstrap

A third-party Android launcher and utility for Roblox, based on [Chevstrap](https://github.com/FrosSky/Chevstrap).

[![License][badge-repo-license]][repo-license]
[![Downloads (Total)][badge-repo-downloads-total]][repo-releases]
[![Downloads (Latest)][badge-repo-downloads]][repo-releases]
[![Version][badge-repo-latest]][repo-latest]
[![Stars][badge-repo-stars]][repo-stargazer]

[Website and info](https://nullstrap.vercel.app/) • [Discord Server](https://discord.gg/v822sD6pRF) • [Latest Release][repo-latest] • [All Releases][repo-releases]

</div>

---

## Features

- **Discord Rich Presence** — Shows the Roblox game you're currently playing through Discord's SDK
- **Server location** — Shows where your current server is located using RoValra, with [ipinfo.io](https://ipinfo.io/) as a fallback.
- **Game history** — View recently played games and rejoin the same server when it is still available (expired, closed, or reserved servers cannot be rejoined).
- **Recent game launcher** — Quick **Play** from Recent Activity, with a landscape loading screen and optional preferred server region for public joins.
- **Preferred server region** — Pick a preferred region when joining public games from Nullstrap. Exact server rejoins are unchanged.
- **Fast Flags (FFlags)** — Configure Fast Flags for supported Roblox clients.
- **Themes & UI options** — Dark, Light, Midnight, Blossom Light, Blossom Dark, and Blossom Gradient themes, plus Compact GUI and Liquid Glass.
- **Update checks** — Checks GitHub releases for newer published Nullstrap versions.
- **Local data** — Settings and app data are stored locally on your device.
- **Quick Private Servers** – A faster way to join private servers, built in nullstrap
## Requirements

- **Android:** 8.0 to 16+
- **RAM:** 2 GB minimum
- **Graphics:** OpenGL ES 3.0 or later
- **Access (feature-dependent):** Shizuku, root (superuser), or a compatible virtual space (such as Dualspace) may be needed for some features/setups.

## Installation

1. Download the latest APK from [**Releases**][repo-latest].
2. Install the APK on your Android device.
3. Open Nullstrap and configure your settings.

## Setup Notes

- **Official downloads only:** Install Nullstrap only from this repository's releases.
- **Discord RPC:** Rich Presence uses SDK and requires the Discord app from Play Store or Authorizing our bot.
- **Permissions/access:** Some features may require Shizuku/root or a compatible virtual space depending on your device and setup.
- **Virtual spaces:** If you use a virtual space (for example Dualspace), configure it properly for your Roblox client.
- **Server rejoin:** Game History can only rejoin servers that are still available.

Stuck during setup? Ask for help in the [Nullstrap Discord server](https://discord.gg/v822sD6pRF).

## Building

### Prerequisites

- Android Studio
- Android SDK / Gradle toolchain
- Familiarity with Gradle and Kotlin

### Build locally
git clone ⁦https://github.com/KohaPaws/Nullstrap.git⁩

cd Nullstrap

./gradlew assembleDebug

You can also use the repository's **CI (Debug)** GitHub Actions workflow for automated debug testing builds.

## FAQ

### Is this malware?
No. The source code is public, so you can inspect it yourself. Only download Nullstrap from the official GitHub releases page.

### Can I get banned for using Nullstrap?
Use Nullstrap responsibly. Avoid modified Roblox clients, exploits, memory manipulation, or unsafe third-party tools. For more information, visit the [Nullstrap repository](https://github.com/KohaPaws/Nullstrap).

### Does Nullstrap require root?
Not always. Some features may require root (superuser) or Shizuku. A virtual space such as Dualspace can also work depending on your setup.

### Why can't I rejoin a server from history?
The server may be expired, closed, or reserved. Only active, joinable servers can be rejoined.

## Credits

- Based on [Chevstrap](https://github.com/FrosSky/Chevstrap), which is based on [Bloxstrap](https://github.com/bloxstraplabs/bloxstrap).
- Thanks to @mstudio45 and @proto-pawz!
- this project is also AI Assisted.
- 
[And Powered By Rovalra](https://www.rovalra.com/)
## License

This project is licensed under the [MIT License](LICENSE).

[badge-repo-license]: https://img.shields.io/github/license/KohaPaws/Nullstrap?style=flat-square&color=7C5CFC
[badge-repo-downloads]: https://img.shields.io/github/downloads/KohaPaws/Nullstrap/latest/total?style=flat-square&color=7C5CFC
[badge-repo-downloads-total]: https://img.shields.io/github/downloads/KohaPaws/Nullstrap/total?style=flat-square&color=7C5CFC
[badge-repo-latest]: https://img.shields.io/github/v/release/KohaPaws/Nullstrap?style=flat-square&color=7C5CFC
[badge-repo-stars]: https://img.shields.io/github/stars/KohaPaws/Nullstrap?style=flat-square&color=7C5CFC

[repo-license]: https://github.com/KohaPaws/Nullstrap/blob/main/LICENSE
[repo-releases]: https://github.com/KohaPaws/Nullstrap/releases
[repo-latest]: https://github.com/KohaPaws/Nullstrap/releases/latest
[repo-stargazer]: https://github.com/KohaPaws/Nullstrap/stargazers
