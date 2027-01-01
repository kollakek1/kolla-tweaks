<div align="center">

<img src="docs/banner.png" alt="Kolla Tweaks — Тихий пульт для громких твиков" width="100%">

# Kolla Tweaks

**Тихий пульт для громких твиков.** Один APK для iQOO Neo10 на OriginOS 7: Root-инструменты, хуки System UI и GameCube через Vector (libxposed API 102) и откаты, которым можно доверять.

[![Release](https://img.shields.io/github/v/release/kollakek1/kolla-tweaks?style=for-the-badge&label=release&color=0E6B55&logo=android&logoColor=white)](https://github.com/kollakek1/kolla-tweaks/releases/latest)
[![CI](https://img.shields.io/github/actions/workflow/status/kollakek1/kolla-tweaks/ci.yml?branch=main&style=for-the-badge&label=CI&color=1E8A84)](https://github.com/kollakek1/kolla-tweaks/actions/workflows/ci.yml)
[![License](https://img.shields.io/badge/license-MIT-1E8A84?style=for-the-badge)](LICENSE)
[![OriginOS 7](https://img.shields.io/badge/OriginOS%207-Android%2017-0E6B55?style=for-the-badge)](docs/verification-checklist.md)
[![libxposed](https://img.shields.io/badge/libxposed-API%20102-4DC2A6?style=for-the-badge&logoColor=white)](app/src/main/resources/META-INF/xposed/module.prop)

[Возможности](#возможности) · [Дизайн](#дизайн) · [Откаты](#откаты-и-безопасность) · [Архитектура](#архитектура) · [Установка](#установка-и-первый-запуск) · [Сборка](#сборка-из-исходников) · [Проверка](#статус-проверки) · [Лицензии](#благодарности-и-лицензии)

</div>

---

## Что это

**Kolla Tweaks 2.0** — личный твикер, выросший из **Kolla Tweaks v1** (Fullscreen AOD) и исследований
[OriginHooks](https://github.com/Doctor1911/OriginHooks), [OriginRE / ZeroXWare](https://github.com/0xPROSTO/OriginRE) и LiquidVivo.
Ему помогает [OneTap Root](https://github.com/kollakek1/onetap-root) — временный Root и запуск Vector на iQOO Neo10.

Это **не** копия чужих приложений и не «ещё один набор переключателей»:

- **Один APK — две роли.** Обычное приложение-менеджер (Compose) и модуль Vector в одном пакете `com.kolla.tweaks`:
  `META-INF/xposed/{module.prop, java_init.list, scope.list}` + единственная точка входа `KollaXposedModule`.
- **Только то, что есть на OriginOS 7.** Каталог собран из 6 твиков: проверенный на Neo10 Fullscreen AOD и 5 хуков с явными ветками OriginOS 7 / Android 17.
  «Мёртвые» функции, требующие чужих версий System UI или закрытых спонсорских компонентов, в каталог не попали.
- **Откат — часть контракта, а не кнопка «на всякий случай».** У каждого твика есть `probe → plan → apply → verify → rollback → verifyRollback`,
  журнал, авто-точки восстановления, безопасный режим и экспорт/импорт конфигурации.
- **Спокойный интерфейс.** Собственный дизайн **«Тихий пут»** (Quiet Control Deck): тёплые поверхности, jade и apricot, Onest + JetBrains Mono,
  честные статусы вместо «магии».

> [!IMPORTANT]
> Проект рассчитан на **iQOO Neo10 (PD2425 / V2425A)**, OriginOS 7 · Android 17, сборка `PD2425_A_17.2.15.3.W10`,
> временный KernelSU LKM Root + Vector v2.2 (libxposed API 102). На других устройствах и сборках возможна
> частичная или нулевая работоспособность хуков — проверяйте по [чек-листу](docs/verification-checklist.md).

## Возможности

| Твик | Что делает | Бэкенд | Риск | Опции | Проверка |
|---|---|---|---|---|---|
| **Fullscreen AOD**<br>`fullscreen_aod` | Полноэкранный Always-On Display: `full_screen_aod_enabled=1`, `ro.vivo.keyguard_full_aod.enable=1` и мягкая перезагрузка Android | Root | Средний | — | **Проверено на Neo10** (скрипт v1 перенесён дословно) |
| **Зазор под виджетом в шторке**<br>`notif_gap_fix` | Убирает пустое место под медиа-виджетом 4×2 в центре уведомлений | Vector · `com.android.systemui` | Средний | — | Порт OriginHooks, ветка OriginOS 7 |
| **Компактный баннер звонка**<br>`compact_call_banner` | Входящие звонки показываются компактным Heads-Up баннером, а не на весь экран | Vector · `com.android.systemui` | Средний | Для всех приложений (вкл.) | Порт OriginHooks, ветки OS 5/6/7 |
| **Стопка Dual SIM в статус-баре**<br>`dual_sim_signal_stack` | Две SIM в одной компактной стопке: шкала сигнала и тип сети рядом | Vector · `com.android.systemui` | Средний | Скрыть тип сети; размер 80–120 % | Порт OriginHooks, ветки OS 5/6/7 |
| **Температуры в панели GameCube**<br>`gamecube_panel_temps` | Строка температуры CPU и батареи в панели производительности GameCube | Vector · `com.vivo.gamecube` | Низкий | — | Порт OriginHooks, ветки OS 5/6/7 |
| **Статистика сессии GameCube**<br>`gamecube_perf_stats` | FPS-график и агрегаты, пинг, ток батареи с прогнозом, память игры | Vector · `com.vivo.gamecube` | Низкий | — | Порт OriginHooks, ветки OS 5/6/7 |

Категория **«Лаунчер и стекло»** уже подготовлена в каталоге и показывает пустое состояние: место для будущих проверенных твиков.
Добавление нового твика не требует переписывать UI или движок — см. [Расширение](#расширение).

> [!TIP]
> Нужен Fullscreen AOD **без запуска приложения** на каждой загрузке? Для KernelSU 3.3.2 есть отдельный модуль
> **[Kolla Fullscreen AOD](https://github.com/kollakek1/kolla-fullscreen-aod)** с WebUI и Action-кнопкой в том же стиле.
> Он использует тот же проверенный рецепт и совместим с Kolla Tweaks (общие ключи `ro.vivo.keyguard_full_aod.enable` и `full_screen_aod_enabled`).

<details>
<summary><b>Root-инструменты и системные экраны</b></summary>

- **Главная** — System Pulse (Root / Vector / Откат в одной карточке), баннер ожидающих перезапуск твиков, категории с прогрессом, активные твики.
- **Твики** — поиск (по названию, описанию, ключевым словам, id), фильтры по статусу/источнику/риску, карточки с черновиками опций и подтверждениями по уровню риска.
- **Откат и копии** — герой-карточка, ошибки (с приоритетом `rollbackFailed`), группы ожидающих перезапуска, активные твики с деталями, остаточные заметки, точки восстановления, экспорт/импорт JSON через системный выбор файла (SAF).
- **Система** — обзор устройства и предпосылок, журнал операций с тёмной консолью и экспортом, проверки здоровья с отчётом в буфер, журнал модуля.
- **Настройки** — тема (системная/светлая/тёмная), технические идентификаторы, лимит точек восстановления (5/10/20), резервные копии, о приложении.
- **Root-инструменты** — проверка Root, карточка Fullscreen AOD, выдача scope, hot reload модуля, перезапуск System UI / GameCube, мягкая и полная перезагрузка, журнал модуля.
- **Безопасный режим** — глобальный рубильник `safe_mode`: модуль снимает все хуки и игнорирует включённые ключи, пока режим активен; откат и выход из режима остаются доступны.

</details>

## Дизайн

**«Тихий пут» (Quiet Control Deck)** — тёплая бумага и глубокие чернила, jade как цвет «живого» состояния, абрикосовый акцент, крупная геометрия 24–30 dp и моноширинные технические значения. Никакого glassmorphism в самом приложении: стекло — это то, что твики делают в OriginOS, а пульт остаётся чётким и быстрым.

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/dashboard-dark.png">
    <source media="(prefers-color-scheme: light)" srcset="docs/dashboard-light.png">
    <img src="docs/dashboard-light.png" alt="Концепт главного экрана Kolla Tweaks — светлая и тёмная темы" width="92%">
  </picture>
  <br>
  <sub>Дизайн-концепт главного экрана (светлая и тёмная темы). В приложении реализован тот же экран на Jetpack Compose.</sub>
</p>

| Роль | Светлая | Тёмная |
|---|---|---|
| Фон / поверхности | `#F1EFE7` · `#FBF9F4` | `#0B100E` · `#131916` |
| Текст | `#181C19` · `#414942` | `#E4EAE4` · `#C0C9C0` |
| Primary (jade) | `#0E6B55` | `#74DDB9` |
| Tertiary (apricot) | `#9A4A25` | `#FFB690` |
| Success / Warning / Info | `#1B6B46` · `#7A5600` · `#3C5CA6` | `#83D9AA` · `#F3C34F` · `#B5C7FF` |

- **Шрифты:** [Onest](https://fonts.google.com/specimen/Onest) (400–800) и [JetBrains Mono](https://www.jetbrains.com/lp/mono/) (400–700), SIL OFL 1.1 — лежат в APK, без сети.
- **Иконки:** Material Rounded + собственные векторные глифы (Kolla mark, орбиты System Pulse, IslandGlyph, EmptyShield).
- **Токены:** [`docs/design-tokens.json`](docs/design-tokens.json) — цвета, типографика, формы, отступы, движение.
- **Иконка приложения:** градиентный tile Kolla mark с чернильной «K» и абрикосовой точкой → `app/src/main/res/drawable/ic_launcher_{background,foreground,monochrome}.xml`.

## Откаты и безопасность

```mermaid
flowchart LR
    P["probe"] --> PL["planApply"]
    PL --> A["apply"]
    A --> V["verifyApplied"]
    V -- "ok" --> ON["Включено"]
    V -- "нужен перезапуск" --> PR["Нужен перезапуск"]
    V -- "ошибка" --> R["авто-откат"]
    R -- "ok" --> E1["Ошибка · значения возвращены"]
    R -- "fail" --> E2["rollbackFailed · блокировка до отката"]
    ON --> RP["planRollback"] --> RB["rollback"] --> VR["verifyRollback"]
    PR --> RP
```

- **Авто-откат при ошибке.** Если `apply` или проверка не прошли, настройки возвращаются, хук снимается; карточка показывает «Ошибка» с подробностями в журнале.
  Если не удался и откат — `rollbackFailed`: повторное включение блокируется до успешного «Повторить откат».
- **Точки восстановления.** Автоматически создаются перед каждым применением, откатом, импортом, safe mode и «Отключить все твики» (по умолчанию хранятся 10, лимит 5/10/20). Восстановление транзакционное: при сбое возвращается предыдущее состояние.
- **Журнал (WAL).** До 200 записей: применение, опции, откаты, перезапуски, safe mode, импорт, системные операции; экспорт в `.txt` через SAF.
- **Безопасный режим.** `safe_mode=true` пишется локально и в remote preferences; `FeatureHost` в каждом процессе снимает все suite, а `ConfigView` считает любые ключи выключенными.
- **Резервные копии.** JSON schema 1: настройки и опции твиков, опционально журнал. Импорт валидирует приложение и схему, игнорирует неизвестные id/ключи с предупреждениями, обрезает значения по диапазонам и показывает diff до применения.
- **Живые хуки.** `FeatureHost` устанавливает suite только при `feature_<id>_enabled=true`; выключение снимает хуки и запускает очистку (остановка сэмплера GameCube, удаление колбэков, снятие network callback).
- **Остаточные эффекты честно показываются.** Например, после отката Fullscreen AOD свойство `ro.vivo.keyguard_full_aod.enable=1` живёт до полной перезагрузки — карточка и «Откат» пишут об этом и предлагают перезагрузить устройство.

## Архитектура

```mermaid
flowchart TB
  subgraph APK["com.kolla.tweaks — один APK"]
    UI["Compose UI · «Тихий пут»"] --> VM["AppViewModel"]
    VM --> ENG["KollaEngine · DefaultKollaEngine"]
    ENG --> AOD["FullscreenAodHandler · Root"]
    ENG --> VH["VectorFeatureHandler"]
    ENG --> META["MetaStore · журнал · точки восстановления · BackupCodec"]
    ENG --> VR["VectorRepository · DefaultVectorRepository"]
    VH --> SS["SettingsStore · local kolla_settings + remote mirror"]
    VR --> SVC["XposedService binder"]
    VR --> CLI["root vector-cli · fallback"]
    ENG --> DIAG["DiagnosticsRunner"]
  end

  subgraph PROC["System UI / GameCube"]
    MOD["KollaXposedModule · libxposed API 102"] --> HOST["FeatureHost · reconcile, safe mode, hot reload"]
    HOST --> SUITES["FeatureSuite × 5 · порты OriginHooks"]
    RP["remote preferences · kolla_settings"] --> HOST
  end

  SS <-->|"IXposedService"| RP
  SVC -.-> RP
  CLI -.->|"scope add · log cat"| PROC
```

- **libxposed API 102, без legacy.** Один Java-entry `com.kolla.tweaks.xposed.KollaXposedModule` в `java_init.list` — обязательное условие hot reload.
  `module.prop`: `minApiVersion=102`, `targetApiVersion=102`, `staticScope=false`, `autoHotReload=true`, `exceptionMode=protective`.
  API-классы не упаковываются в APK (`compileOnly`): Vector проверяет, что `XposedModule` загружен фреймворком.
- **Конфигурация.** Локальные `SharedPreferences("kolla_settings")` — источник истины; зеркало в libxposed remote preferences `kolla_settings`
  (хуки читают live-диффы). Ключи `ui_*` не зеркалируются, метаданные движка — в `kolla_meta`. Опции: `call_banner_all_apps`,
  `signal_stack_hide_type`, `signal_stack_type_scale`.
- **Scope.** Рекомендуются `com.android.systemui` и `com.vivo.gamecube`; `system` не нужен — в модуле нет system_server-хуков.
  Выдача — через Vector Manager или `vector-cli scope add com.kolla.tweaks …` (union-safe, включает модуль).
- **Binder обязателен для включения Vector-твиков.** Remote preferences пишутся только через `IXposedService` (`XposedProvider`).
  Если доступен лишь root CLI (binder не подключён), твики показывают «Недоступно» и не создают ложного «Включено»;
  после выдачи scope достаточно закрыть и заново открыть приложение.
- **Pending restart.** Если служба связана и целевой процесс уже загрузил модуль, изменения применяются сразу по remote prefs.
  Иначе твик ждёт перезапуск System UI / GameCube; после перезапуска `getRunningTargets()` подтверждает загрузку, а при CLI-fallback — локальная квитанция.
- **Сборка.** Release: R8 + resource shrinking → **1 DEX (~2,9 МБ)** и APK ~1,9 МБ. Это важно: Vector читает все `classesN.dex` в SharedMemory
  при каждой загрузке модуля и отображает их в каждом scoped-процессе (debug-сборка с 14 DEX для повседневного использования не рекомендуется).

<details>
<summary><b>Структура репозитория</b></summary>

```text
app/src/main/
├── java/com/kolla/tweaks/
│   ├── feature/            FeatureIds, KollaCatalog (6 твиков, 5 категорий), TweakConfig
│   ├── core/               KollaEngine, TweakHandler, RootShell, DiagnosticsRunner
│   │   ├── handlers/       FullscreenAodHandler, VectorFeatureHandler
│   │   ├── store/          MetaStore, JournalCodec, RestorePointCodec, OptionValues
│   │   ├── backup/         BackupCodec (schema 1)
│   │   ├── vector/         VectorRepository, DefaultVectorRepository, VectorCliParser
│   │   └── diag/           DiagnosticsRunner
│   ├── data/               SettingsStore (local + remote mirror)
│   ├── xposed/             KollaXposedModule, FeatureHost, FeatureSuite/Installer, FeatureCatalog
│   │   └── suites/         NotifGapFix, CompactCallBanner, DualSimSignalStack, GameCubePanelTemps, GameCubePerfStats
│   ├── ui/                 AppViewModel, KollaRoot, тема «Тихий пут», компоненты, экраны
│   ├── KollaApp.kt / KollaContainer.kt / MainActivity.kt
├── resources/META-INF/xposed/   module.prop · java_init.list · scope.list
├── res/font/               onest_variable.ttf · jetbrains_mono_variable.ttf
├── res/drawable/           иконка: ic_launcher_{background,foreground,monochrome}.xml
app/libs/                   libxposed API/service/interface 102.0.0 (vendored classes.jar)
app/src/test/               161 юнит-тест
docs/                       баннер, дизайн-концепт, токены, чек-лист проверки, шрифты
```

</details>

## Установка и первый запуск

1. Скачайте **release-APK** из [Releases](https://github.com/kollakek1/kolla-tweaks/releases/latest) и установите на телефон.
2. Запустите временный Root и выдайте доступ `com.kolla.tweaks` в **KernelSU Manager → Суперпользователь**.
3. Откройте Kolla Tweaks → **Система**. Нажмите **«Выдать scope»** (или включите модуль и отметьте `com.android.systemui`,
   `com.vivo.gamecube` в Vector Manager).
4. **Закройте и заново откройте Kolla Tweaks.** Vector доставит `IXposedService` через `com.kolla.tweaks.XposedService`;
   в «Системе» Vector станет «Vector подключён» вместо «Только CLI».
5. В **Root-инструментах** перезапустите **System UI** (и при необходимости **GameCube** — после остановки откройте GameCube вручную).
6. Включайте твики по одному и проверяйте результат. Откат — выключателем на карточке или в разделе **«Откат»**.
   При проблемах: **«Отключить все твики»** или **«Безопасный режим»**.

> [!TIP]
> Перед экспериментами с хуками сделайте резервную копию: **Откат → Экспортировать копию**. Если System UI не запускается,
> отключите модуль `com.kolla.tweaks` в Vector Manager и перезагрузите устройство — без модуля хуки не загружаются, настройки останутся в приложении.

Пошаговый план проверки на устройстве — [`docs/verification-checklist.md`](docs/verification-checklist.md).

## Сборка из исходников

**Требования:** JDK 17, Android SDK Platform 35 + Build-Tools 35, Gradle 8.9 через wrapper.

```powershell
git clone https://github.com/kollakek1/kolla-tweaks.git
cd kolla-tweaks

# 161 юнит-тест
.\gradlew.bat :app:testDebugUnitTest --console=plain

# 0 ошибок lint (только информационные предупреждения)
.\gradlew.bat :app:lintDebug --console=plain

# Release APK (R8 + resource shrink, debug-подпись для личной сборки)
.\gradlew.bat :app:assembleRelease --console=plain
# → app\build\outputs\apk\release\app-release.apk
```

- Toolchain: **Gradle 8.9 · AGP 8.7.3 · Kotlin 2.0.21 · Compose BOM 2024.10.01 (Compose 1.7.5, Material3 1.3.1) · compileSdk 35 · minSdk 26 · targetSdk 35**.
- `io.github.libxposed:api:102.0.0` — `compileOnly`; `service`/`interface` 102.0.0 — вендорные JAR в `app/libs/`
  (AAR требуют `compileSdk 37`, подробности в [`app/libs/README.md`](app/libs/README.md)).
- Release подписывается локальным debug-ключом. Для публикации CI-релиза настройте собственный keystore;
  APK из GitHub Releases этого репозитория собираются локально тем же ключом, чтобы обновления ставились поверх без удаления.

## Расширение

Новый твик добавляется в четыре шага, UI и движок подхватывают его из каталога:

1. **`feature/FeatureIds.kt`** — id и ключи опций (если есть).
2. **`feature/KollaCatalog.kt`** — `FeatureSpec`: категория, группа, название, описание, бэкенд, риск, scope, restart, опции, ключевые слова.
3. **Менеджер** — `TweakHandler` в `core/handlers/` и регистрация в `DefaultKollaEngine`.
4. **Модуль (для Vector-твиков)** — `FeatureSuite` в `xposed/suites/` + строка в `xposed/FeatureCatalog.createSuites()` и нужный пакет в `META-INF/xposed/scope.list`.

```kotlin
class MyHookSuite : FeatureSuite {
    override val id = FeatureIds.MY_HOOK

    override fun appliesTo(target: TargetInfo) =
        !target.isSystemServer && target.packageName == "com.android.systemui"

    override fun install(installer: FeatureInstaller, target: TargetInfo, config: ConfigView) {
        val cl = target.classLoader ?: error("no SystemUI classloader")
        val m = cl.loadClass("com.vivo.systemui.SomeClass").getDeclaredMethod("someMethod")
        installer.hook(m, "someMethod", XposedInterface.ExceptionMode.PROTECTIVE) { chain ->
            if (config.enabled(id)) { /* tweak */ }
            chain.proceed()
        }
        installer.onUninstall { /* остановить потоки, снять колбэки */ }
    }
}
```

Обязательные правила: дефолт — выключено; `config.enabled(id)` читается на каждом вызове (мгновенное выключение + `safe_mode`);
все побочные эффекты отменяются в `installer.onUninstall`; ошибки установки не должны ломать другие suite (их ловит `FeatureHost`).

## Статус проверки

| Что | Статус |
|---|---|
| Юнит-тесты (движок, бэкап, парсер `vector-cli`, `FeatureHost`, UI-логика) | **161 / 161** |
| Android Lint | **0 ошибок** (только информационные предупреждения) |
| Debug / Release сборка | Успешно; release: 1 DEX ~2,9 МБ, APK ~1,9 МБ |
| Release APK: `META-INF/xposed/*`, `java_init.list`, `XposedProvider`, отсутствие `io.github.libxposed.api.*` в DEX | Проверено |
| Fullscreen AOD на iQOO Neo10 (v1: скрипт, мягкая перезагрузка, откат) | **Проверено на устройстве**; в v2 скрипт перенесён дословно, UI-поток проверяется по чек-листу |
| 5 хуковых портов (System UI, GameCube) | Компиляция, статический аудит, юнит-тесты хоста; **рантайм на Neo10 не проверялся** — телефон был отключён во время сборки |
| SAF-экспорт/импорт, доставка binder через `XposedProvider` | Не проверялись на устройстве |

Честные границы: хуки — это отражение (reflection) по внутренним классам OriginOS; на другой сборке возможен «тихий» no-op
или ошибка установки suite (она логируется и откатывается, остальные твики продолжают работать). После проверки на устройстве
статус в таблице и каталоге будет обновлён.

## Благодарности и лицензии

| Компонент | Лицензия | Использование |
|---|---|---|
| **Kolla Tweaks** | [MIT](LICENSE) | Собственный код: UI, движок, откаты, Vector bridge, обвязка модуля |
| **OriginHooks** (Doctor1911) | MIT | Адаптированные порты: `NotificationGapFixHook`, `CompactCallHeadsUpHook`, `DualSimSignalStackHook`, `GameCubePanelTempsHook`, `GameCubePerfStatsHook` |
| **libxposed** api / service / interface 102.0.0 | Apache-2.0 | API модуля (`compileOnly`), клиент `IXposedService` (вендорные JAR) |
| **OriginRE (ZeroXWare)** | GPLv3 + §7 | Только исследование: паттерны `vector-cli`/scope-sync, диагностика, бэкап. Код не копировался |
| **LiquidVivo** | GPL-3.0 / закрытый | Только исследование и дизайн-анализ. Код и ассеты не копировались |
| **Onest**, **JetBrains Mono** | SIL OFL 1.1 | Шрифты в APK и документации |

Файлы OriginHooks под NeOrigin Non-Commercial и GPL-3.0, закрытые компоненты LiquidVivo, а также арт и код OriginRE в проект не включены.
Полные тексты лицензий и attributions — в [`NOTICE.md`](NOTICE.md) и [`app/src/main/assets/licenses/`](app/src/main/assets/licenses/).

## Дисклеймер

Личный неофициальный проект, не связанный с vivo / iQOO / Google / LSPosed / Vector. Использование Root и модификация системных
приложений — на ваш риск. Root временный и теряется после перезагрузки; перед экспериментами делайте резервную копию.
Не используйте проект для обхода лицензий, платных функций или распространения чужих закрытых компонентов.

<div align="center">
<br>
<sub>Сделано для <b>iQOO Neo10</b> · OriginOS 7 · Android 17 · PD2425_A_17.2.15.3.W10</sub>
</div>
