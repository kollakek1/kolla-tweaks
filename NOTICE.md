# Kolla Tweaks — лицензии и благодарности

Kolla Tweaks 2.0 — собственное приложение-твикер для iQOO Neo10 (OriginOS 7 / Android 17).
Собственный код проекта распространяется под лицензией MIT (см. `LICENSE`).
Оно не является форком OriginHooks, OriginRE (ZeroXWare) или LiquidVivo и не использует их имя,
иконки, ресурсы или бинарные файлы.

## Сторонний код

| Компонент | Источник | Лицензия | Где используется |
|---|---|---|---|
| libxposed API 102 (`io.github.libxposed:api:102.0.0`) | https://github.com/libxposed/api | Apache-2.0 | `compileOnly`; поставляется фреймворком Vector во время работы |
| libxposed service / interface 102 (`io.github.libxposed:service:102.0.0`, `interface:102.0.0`) | https://github.com/libxposed/service | Apache-2.0 | Вендорные `app/libs/libxposed-{service,interface}-102.0.0.jar` (клиент `IXposedService` в manager-части) |
| OriginHooks — `NotificationGapFixHook`, `CompactCallHeadsUpHook`, `DualSimSignalStackHook`, `GameCubePanelTempsHook`, `GameCubePerfStatsHook` | https://github.com/Doctor1911/OriginHooks (commit `c831f71`) | MIT, Copyright (c) 2026 Doctor1911 | Адаптированные порты в `xposed/suites/*Suite.kt` (см. ниже) |

### OriginHooks (MIT)

В `xposed/suites/` используются производные работы от MIT-лицензированного кода OriginHooks:

- `NotifGapFixSuite.kt` ← `NotificationGapFixHook.kt`
- `CompactCallBannerSuite.kt` ← `CompactCallHeadsUpHook.kt`
- `DualSimSignalStackSuite.kt` ← `DualSimSignalStackHook.kt`
- `GameCubePanelTempsSuite.kt` ← `GameCubePanelTempsHook.kt`
- `GameCubePerfStatsSuite.kt` ← `GameCubePerfStatsHook.kt`

Файлы OriginHooks, распространяемые под NeOrigin Non-Commercial License (`AodMusicCoverHook`,
`IslandGlowHook`, `IslandLauncherHook`, `IslandSystemEventsHook`) и GPL-3.0
(`MusicPlayPanelHook`, `SafeMediaVolumeUnlockHook`), в Kolla Tweaks не включены.

```
MIT License

Copyright (c) 2026 Doctor1911

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## Шрифты

- **Onest** (variable) — SIL Open Font License 1.1, `assets/licenses/OFL-Onest.txt`
- **JetBrains Mono** (variable) — SIL Open Font License 1.1, `assets/licenses/OFL-JetBrainsMono.txt`

## Идеи и исследования

Архитектура, дизайн и подбор функций опираются на открытые исследования:
OriginHooks (MIT-часть), OriginRE / ZeroXWare (GPLv3 + §7 — код не копировался),
LiquidVivo (открытые GPL-3.0 компоненты `glass-renderer` и снапшот `originos-effects` —
код не копировался; закрытые спонсорские компоненты не используются). Дизайн-концепция
«Тихий пульт» (Quiet Control Deck) разработана для Kolla Tweaks.
