# Third-party notice: HyperLyric

The source under `src/main/java/com/lidesheng/hyperlyric/` is derived from

- Project: HyperLyric — https://github.com/limczhh/HyperLyric
- Commit: `6657609ff6e6dfc4d7473f1a1351fa4da5c18b0c` (2026-12-26, v8.2)
- License: GNU General Public License v3.0 (see `LICENSE-HyperLyric.txt`)

HyperCeiler is licensed under AGPL-3.0; GPL-3.0 and AGPL-3.0 are compatible copyleft licenses.
Modifications for this integration:

1. `hook/HookEntry.kt` was adapted from an independent `XposedModule` subclass to `HyperLyricHookEntry`, which runs on HyperCeiler's existing libxposed module instance and reads HyperCeiler's preference adapter.
2. `root/lyricenhancement/LyricEnhancementCoordinator.kt` and `root/utils/HookLogger.kt` read preferences from `HookRuntimeContext` (the host-adapted store) instead of HyperLyric's own remote preference groups.
3. `BuildConfig.kt` supplies HyperCeiler's module package and version metadata instead of a standalone app id.
4. Standalone Compose UI, services, tiles, preference bridges and the Launcher/Application class were not copied.
