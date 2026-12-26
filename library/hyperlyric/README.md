# HyperLyric Super Island engine (vendored)

This module is a source-level integration of [HyperLyric](https://github.com/limczhh/HyperLyric) commit `6657609ff6e6dfc4d7473f1a1351fa4da5c18b0c` (v8.2, 2026-12-26).

It contains the upstream SystemUI-side runtime used by the **Xposed module + SuperLyric** lyrics path:

- `hook/`: libxposed entry adapter, prefs dispatcher, runtime controller and hook installer
- `root/`: SuperLyric source, lyric session arbitration, Super Island rendering/injection, effects and whitelist hooks
- `lyric/`: lyric models, policies and the custom word-synced lyric view engine
- `common/`: shared preference policies and media/color helpers

Upstream standalone UI/service/online-provider sources are not included. `BuildConfig.kt` and the `HyperLyricHookEntry` refactor in `hook/HookEntry.kt` are the only HyperCeiler-specific changes needed to run the engine inside HyperCeiler's single `XposedInitEntry` (see `NOTICE.md`).

Upstream is licensed under GPL-3.0; see `LICENSE-HyperLyric.txt` and `NOTICE.md`. HyperCeiler as a whole is distributed under AGPL-3.0.
