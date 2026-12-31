<p align="center">
  <img src="assets/brand/logo-circle.png" alt="Git Store logo" width="140"/>
</p>

<h1 align="center">Git Store</h1>

<p align="center">
  <b>The app store for Android apps on GitHub.</b><br/>
  Find great open-source apps and install them straight from their GitHub releases.<br/>
  No account needed. No analytics. Open source.
</p>

<p align="center">
  <a href="https://github.com/Darkmintis/GitStore/releases/latest"><img src="https://img.shields.io/badge/Download%20APK-latest%20release-3DDC84?style=for-the-badge&amp;logo=android&amp;logoColor=white" alt="Download the latest APK"/></a>
</p>

<p align="center">
  <a href="https://github.com/Darkmintis/GitStore/releases/latest"><img src="https://img.shields.io/github/v/release/Darkmintis/GitStore?label=release&amp;style=flat-square" alt="Latest release"/></a>
  <a href="https://github.com/Darkmintis/GitStore/releases"><img src="https://img.shields.io/github/downloads/Darkmintis/GitStore/total?style=flat-square" alt="Total downloads"/></a>
  <a href="https://github.com/Darkmintis/GitStore/stargazers"><img src="https://img.shields.io/github/stars/Darkmintis/GitStore?style=flat-square" alt="Stars"/></a>
  <a href="https://github.com/Darkmintis/GitStore/actions/workflows/ci.yml"><img src="https://github.com/Darkmintis/GitStore/actions/workflows/ci.yml/badge.svg" alt="CI"/></a>
  <a href="LICENSE"><img src="https://img.shields.io/github/license/Darkmintis/GitStore?style=flat-square" alt="License"/></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B-3DDC84?style=flat-square&amp;logo=android&amp;logoColor=white" alt="Android 7.0+"/>
</p>

<p align="center">
  <img src="assets/screenshots/home.png" alt="Home screen with trending apps" width="200"/>
  <img src="assets/screenshots/search.png" alt="Searching for an app" width="200"/>
  <img src="assets/screenshots/repo-details.png" alt="App details with install button" width="200"/>
  <img src="assets/screenshots/profile.png" alt="Settings and themes" width="200"/>
</p>

---

## Why Git Store?

Some of the best Android apps are published only on GitHub. Getting them usually means finding the repository, digging through its releases and guessing which APK fits your phone. Git Store does that for you.

- **Discover** apps you would not have found, in Trending, New and Popular lists
- **Search instantly** through 5,000+ apps that publish an APK
- **Get the right file**: Git Store picks the APK that matches your phone's processor
- **Stay in control**: no Git Store account, no server of ours between you and the download

## Features

**Find apps**
- Trending, New and Popular lists of projects with Android releases
- Instant search of an app list kept on your phone, which does not use up your GitHub rate limit, plus **Search GitHub** for anything not in it
- Search in all fields, name only, or name and description; filter by language; sort by best match, stars or forks
- READMEs, release notes, stats and developer profiles inside the app

**Install and manage**
- One-tap download and install, with background downloads and progress notifications
- Apps you install show an **Update** button on their page when a newer release is out
- Open or uninstall your apps from **Downloads**
- Save favourites, and browse the repositories you have starred
- Git Store tells you when a new version of itself is available

**Make it yours**
- Material 3 Expressive design with dynamic colour, five more palettes and AMOLED black
- English, German, Spanish, French, Japanese, Russian and Chinese
- Optional translation of app descriptions and READMEs

## Install

1. Download `GitStore-<version>.apk` from the [latest release](https://github.com/Darkmintis/GitStore/releases/latest).
2. Open the file. When Android asks, allow your browser or file manager to install unknown apps.
3. Open Git Store. Signing in with GitHub is optional.

Requires Android 7.0 or newer.

## Privacy and safety

- No analytics, no crash reporting and no ad networks. Settings shows a link to another app by the same developer, loaded from `darkmintis.dev`.
- Signing in uses GitHub's device flow, so you never type your password into Git Store. The token is stored encrypted on your phone.
- App lists and searches come from GitHub and jsDelivr. Text is sent to the MyMemory translation service only when translation is used; automatic translation is off by default.
- Git Store does **not** review or scan the apps it lists. APKs come directly from each project's own GitHub release, so install apps from developers you trust.

## FAQ

**Do I need a GitHub account?**
No. Signing in raises GitHub's rate limit and shows your starred repositories.

**Why does Android warn me during install?**
Android shows this for any app installed outside Google Play.

**Android says the package appears to be invalid.**
The download was probably interrupted, for example by switching networks. Delete the file and download it again.

**Where does the app list come from?**
A daily job finds public repositories whose releases include an APK. The data and the script are open in [GitStore-data](https://github.com/Darkmintis/GitStore-data).

## Build from source

You need JDK 21 and the Android SDK.

```bash
git clone https://github.com/Darkmintis/GitStore.git
cd GitStore
./gradlew assembleDebug
```

Built with Kotlin, Jetpack Compose (Material 3 Expressive), Navigation 3, Koin, Ktor, Room, DataStore and Coil.

## Contributing

Bug reports, feature ideas and pull requests are welcome. Start with [CONTRIBUTING.md](CONTRIBUTING.md), and report security problems privately as described in [SECURITY.md](SECURITY.md).

**If Git Store is useful to you, [star the repository](https://github.com/Darkmintis/GitStore) and share it with a friend.** It is the easiest way to help other people find it.

## Credits

Git Store is an Android-focused app store inspired by [komi-store](https://github.com/komi-store/komi-store).

## License

Apache License 2.0, see [LICENSE](LICENSE).

## Disclaimer

Git Store is not affiliated with GitHub, Inc. APKs are downloaded from the repositories' own release assets; install them at your own risk.
