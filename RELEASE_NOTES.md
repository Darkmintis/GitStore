# What's New in v1.5.0

Home lists move to a dedicated data repo, search works from an on-device catalog, Downloads gains full app management, and Git Store can now prompt when a new release is out.

### Highlights
- **Faster home** - Trending, New and Popular load from `Darkmintis/GitStore-data` via jsDelivr and are cached on-device. Daily lists no longer depend on GitHub API searches.
- **Search that works** - search uses the on-device GitStore-data catalog first, with no GitHub API calls on the normal path. Name matches come first (exact, then prefix, then contains), followed by description and topic matches, so searching `termux` puts the real app on top.
- **Downloads app management** - see installed state, open an installed app, or uninstall it from the Downloads list; package changes are detected while the app is running.
- **Update prompt** - on launch, if a newer Git Store release exists, choose Update / Later / Ignore.

### Improvements
- Search falls back to GitHub only when the catalog has no match, with release checks capped so it doesn't burn through the rate limit.
- Live search is wider: name + description, quoted terms, forks included, and prerelease APKs accepted when they ship an `.apk`.
- Release checks now surface GitHub rate limits properly.
- Git Store's own update APKs no longer appear as catalog downloads in Downloads.
- Legacy ≤1.4.x clients keep working: app-repo discovery still fills `cached-data/` until enough users upgrade (see `TODO.md`).
- v1.5 falls back to the legacy trending CDN URL if the data repo is empty or lagging.
- Background downloads, Install downloaded / Reinstall, and notification deep-links from 1.4.x remain.

### Under the Hood
- GitStore-data snapshots: `cdn.jsdelivr.net/gh/Darkmintis/GitStore-data@main/{trending,new,popular,catalog}/apps.json`
- Discovery still runs in this app repo for old clients; GitStore-data runs its own discovery for v1.5+.
- Version: **1.5.0** (10500)
