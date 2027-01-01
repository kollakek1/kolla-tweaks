# Kolla Tweaks 2.0

Единый твикер для **iQOO Neo10 (PD2425)** на **OriginOS 7 / Android 17** (сборка
`PD2425_A_17.2.15.3.W10`): root-твики, хуки System UI и GameCube через Vector (LSPosed,
libxposed API 102) и полноценный центр откатов — в одном APK `com.kolla.tweaks`.

Дизайн — «Тихий пульт» (Quiet Control Deck): тёплые поверхности, jade/apricot акценты,
Onest + JetBrains Mono, вкладки **Главная · Твики · Откат · Система · Настройки** и
отдельный экран **Root-инструменты**.

## Что внутри

| Твик | Категория | Бэкенд | Риск | Статус |
|---|---|---|---|---|
| Fullscreen AOD | Экран блокировки и AOD | Root | Средний | Проверено на iQOO Neo10 (OriginOS 7) |
| Зазор под виджетом в шторке | Xposed и System UI | Vector · `com.android.systemui` | Средний | Ветка OriginOS 7 (OriginHooks) |
| Компактный баннер звонка | Xposed и System UI | Vector · `com.android.systemui` | Средний | Ветка OriginOS 7 (OriginHooks) |
| Стопка Dual SIM в статус-баре | Остров и статус-бар | Vector · `com.android.systemui` | Средний | Ветка OriginOS 7 (OriginHooks) |
| Температуры в панели GameCube | Игры и GameCube | Vector · `com.vivo.gamecube` | Низкий | Ветка OriginOS 7 (OriginHooks) |
| Статистика сессии в GameCube | Игры и GameCube | Vector · `com.vivo.gamecube` | Низкий | Ветка OriginOS 7 (OriginHooks) |

Категория «Лаунчер и стекло» подготовлена и появится, когда будут подключены проверенные
твики (обработчик = запись в каталоге + `TweakHandler` + suite для Vector).

Все Vector-твики **по умолчанию выключены**, устанавливаются только при включённом ключе
`feature_<id>_enabled` в remote preferences `kolla_settings` и имеют живые проверки
состояния/отката. Глобальный `safe_mode` мгновенно отключает все suite в модуле.

## Архитектура (кратко)

- **Один APK = manager + модуль.** `META-INF/xposed/{module.prop, java_init.list, scope.list}`,
  единственная точка входа `com.kolla.tweaks.xposed.KollaXposedModule`, libxposed API 102,
  `autoHotReload=true`, `staticScope=false`.
- **Конфиг:** локальные `SharedPreferences("kolla_settings")` — источник истины; зеркало в
  libxposed remote preferences `kolla_settings` (хуки читают live-диффы). Ключи `ui_*` не
  зеркалируются. `META-INF/xposed/scope.list` рекомендует `com.android.systemui` и
  `com.vivo.gamecube`.
- **Движок:** `KollaEngine` + `TweakHandler` (`probe → planApply → apply → verifyApplied →
  planRollback → rollback → verifyRollback`), журнал (WAL, 200 записей), точки восстановления
  (по умолчанию 10), безопасный режим, экспорт/импорт резервной копии JSON (schema 1, только
  через системный выбор файла SAF).
- **Vector bridge:** `XposedService` binder (scope, running targets, hot reload, remote prefs) +
  fallback через root `vector-cli` (`/data/adb/lspd/cli`): `scope add` (union-safe, включает
  модуль), `scope ls`, `modules ls -e`, `log cat`.
- **Root-инструменты:** проверка Root, Fullscreen AOD (вкл/откат), выдача scope, перезапуск
  System UI / GameCube, мягкая перезагрузка (`ksud soft-reboot`), полная перезагрузка,
  горячая перезагрузка модуля, журнал модуля.
- **Диагностика:** проверки Root, сборки, Vector, модуля, scope, целевых процессов и каждого
  твика; журнал модуля (`VectorContext`).

Подробный контракт: `unified/ARCHITECTURE.md` (вне репозитория приложения) и KDoc в
`app/src/main/java/com/kolla/tweaks/core/`.

## Сборка

```powershell
cd KollaTweaks
.\gradlew.bat :app:testDebugUnitTest --console=plain
.\gradlew.bat :app:assembleDebug :app:assembleRelease --console=plain
```

- Toolchain: Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21, compileSdk 35, minSdk 26, targetSdk 35.
- Release: R8 + resource shrinking (важно для размера DEX, который Vector отображает в каждом
  scoped-процессе). Подписывается debug-ключом (личная сборка).
- `app/libs/libxposed-{service,interface}-102.0.0.jar` — вендорные `classes.jar` из Maven
  (AAR требуют compileSdk 37, поэтому используются JAR; см. `app/libs/README.md`).

## Установка и первичная настройка (телефон)

1. Установить **release**-APK (`app-release.apk`; debug-сборка содержит 14 DEX и заметно
   тяжелее для Vector: он отображает все DEX в каждом scoped-процессе). Выдать Root для
   `com.kolla.tweaks` в KernelSU Manager → Суперпользователь (на устройстве root временный,
   до перезагрузки).
2. Открыть Kolla Tweaks → «Система» → «Выдать scope» (через `vector-cli scope add`), либо
   включить модуль и отметить `com.android.systemui` и `com.vivo.gamecube` в Vector Manager.
   После выдачи scope **закройте и откройте Kolla Tweaks заново** (или перезапустите Vector):
   manager-часть получает `IXposedService` через `XposedProvider` при повторном старте
   приложения. Пока служба не подключена (доступен только CLI), Vector-твики показывают
   «Недоступно»: через root-CLI нельзя записать remote preferences, поэтому включение
   блокируется, чтобы не создать ложное «Включено».
3. Перезапустить System UI (Root-инструменты) и GameCube (если планируется использовать):
   после перезапуска хуки загружаются в процесс и получают remote preferences live.
4. Включать твики по одному, проверять результат; откат — в разделе «Откат» или выключателем
   на карточке. При проблемах — «Отключить все твики» / «Безопасный режим» (модуль читает
   `safe_mode` и не устанавливает ни одного хука).

Подробный чек-лист проверки после подключения телефона: `unified/research/verification-checklist.md`.

## Лицензии

См. [NOTICE.md](NOTICE.md). Порты хуков — MIT (OriginHooks, Copyright (c) 2026 Doctor1911);
libxposed — Apache-2.0; шрифты Onest и JetBrains Mono — SIL OFL 1.1.
