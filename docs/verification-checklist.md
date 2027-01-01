# Чек-лист проверки Kolla Tweaks 2.0 на iQOO Neo10 после подключения телефона

Устройство: iQOO Neo10 (PD2425 / V2425A), OriginOS 7 / Android 17, `PD2425_A_17.2.15.3.W10`,
временный KernelSU LKM (root до перезагрузки) + Vector v2.2 (libxposed API 102).
Сборка: `KollaTweaks/app/build/outputs/apk/release/app-release.apk` (или debug для логов).

## 0. До установки

1. Телефон на связи (`adb devices`), root активен: `adb shell su -c id` → `uid=0`.
2. Vector работает: `adb shell su -c '/data/adb/lspd/cli status'`.
3. Сохранить текущее состояние для сравнения:
   - `adb shell settings get secure full_screen_aod_enabled`
   - `adb shell settings get secure doze_always_on`
   - `adb shell su -c getprop ro.vivo.keyguard_full_aod.enable`
   - `adb shell su -c '/data/adb/lspd/cli scope ls com.kolla.tweaks'` (должно быть пусто/нет строк)
4. Установить APK: `adb install -r KollaTweaks\app\build\outputs\apk\release\app-release.apk`.
   Проверить, что Vector видит модуль: `adb shell su -c '/data/adb/lspd/cli modules ls'` — строка
   `com.kolla.tweaks` (версия 2.0.0 / versionCode 2).

## 1. Manager UI (без включения хуков)

1. Запуск: `adb shell am start -n com.kolla.tweaks/.MainActivity`.
2. Главная: System Pulse показывает Root «Активен · до перезагрузки»; Vector: либо «Подключён»
   (если binder связался), либо «Не найден/CLI»; откат — 0 снимков; счётчики категорий.
3. Твики: 5 категорий, 6 карточек; поиск (например «AOD», «звонок», «GameCube»); фильтры.
4. Система: сборка `PD2425_A_17.2.15.3.W10` поддерживается; проверки Root/Vector/сборки.
5. Скриншоты светлой/тёмной темы: `adb exec-out screencap -p > ...` (для README).

## 2. Root-инструменты

1. «Проверить Root» → «Root активен».
2. «Выдать scope» (или кнопка на карточке Vector-твика): выполняется
   `vector-cli scope add com.kolla.tweaks com.android.systemui com.vivo.gamecube` (проверить
   `scope ls com.kolla.tweaks` → обе строки, модуль включён). После выдачи scope закрыть и
   заново открыть Kolla Tweaks: Vector должен доставить `IXposedService` через
   `com.kolla.tweaks.XposedService` (в «Системе» Vector станет «Vector подключён», а не
   «Только CLI»). Если binder не пришёл — перезапустить приложение/Vector; без binder
   Vector-твики намеренно недоступны (remote prefs пишутся только через службу).
3. «Перезапустить System UI» → SystemUI поднимается, в логе модуля
   (`adb logcat -s VectorContext`) должно появиться `loaded process=com.android.systemui ...`
   и при включённых твиках — `installed suite=...`. Если binder не связан, проверить
   `adb shell su -c '/data/adb/lspd/cli log cat'`.
4. «Перезапустить GameCube» → `am force-stop com.vivo.gamecube`; затем открыть GameCube
   вручную — модуль загрузится при старте приложения, а Kolla Tweaks после возврата в
   приложение увидит цель `com.vivo.gamecube` как `UP_TO_DATE`.

## 3. Fullscreen AOD (Root, проверенный твик)

1. Выключить (откат) перед тестом: состояние уже `0/0`; если prop=1 — холодная перезагрузка.
2. Включить твик в карточке → подтверждение (мягкий риск, «Включить и перезагрузить»).
   Приложение покажет блокирующий оверлей; телефон мягко перезагрузится (20–40 с), root
   сохранится.
3. После загрузки открыть Kolla Tweaks → карточка «Включено», проверено; проверить:
   - `settings get secure full_screen_aod_enabled` → 1
   - `getprop ro.vivo.keyguard_full_aod.enable` → 1
   - на реальном экране блокировки AOD полноэкранный.
4. Откат: выключить твик → настройки 0, в карточке примечание про prop до полной перезагрузки.
   Убедиться: `full_screen_aod_enabled=0`, `doze_always_on=0`; AOD выключен.

## 4. Vector-твики — включать по одному, проверяя лог

Перед каждым: `adb logcat -c`; открыть/перезапустить целевое приложение; смотреть
`adb logcat -s VectorContext KollaTweaks` и `vector-cli log cat`.

1. **Зазор под виджетом в шторке** (`notif_gap_fix`): включить → шторка с медиа-виджетом 4×2;
   зазор под карточкой должен исчезнуть, следующие уведомления подтянуться. В логе —
   `Hooked VivoStackScrollAlgorithm.resetViewStates` и `Adjusted mix card ViewState height`.
2. **Компактный баннер звонка** (`compact_call_banner`): включить; позвонить себе через
   Telegram/WhatsApp (или обычный звонок) при разблокированном экране → компактный HUN сверху,
   свайп скрывает, уведомление остаётся. Проверить опцию «Применять ко всем приложениям»
   (выкл → только мессенджеры).
3. **Стопка Dual SIM** (`dual_sim_signal_stack`): включить → в статус-баре две SIM в стопке;
   опции «Скрыть тип сети» и «Размер индикатора сети» (80–120 %) применяются без перезапуска.
4. **Температуры GameCube** (`gamecube_panel_temps`): включить → открыть GameCube → панель
   производительности → строка CPU/батарея.
5. **Статистика GameCube** (`gamecube_perf_stats`): включить → панель GameCube → график FPS,
   агрегаты, пинг, батарея, память. Проверить, что при выключении сэмплер останавливается
   (`installed/uninstalled suite=gamecube_perf_stats` в логе).

Если какой-то suite не установился: в логе будет `install failed suite=<id>; rolled back` с
причиной (ClassNotFound / NoSuchMethod / поле не найдено). Это ожидаемая деградация: остальные
твики и модуль продолжают работать; такой твик оставить выключенным и зафиксировать причину.

## 5. Откаты, журнал, безопасный режим, копии

1. Выключить любой Vector-твик → в логе `uninstalled suite=<id>` (в течение секунды, без
   перезапуска). Проверить, что эффект пропал.
2. Карточка → «Откатить» на включённом твике → статус «Выключено», запись в журнале.
3. «Отключить все твики» (Откат) → все выключены; журнал/снимок созданы.
4. «Безопасный режим» → вкл: все твики выключены, `safe_mode=true` в prefs; в логе модуля
   `uninstalled suite=...` для всех. Попытка включить твик заблокирована. Выкл → можно
   включать снова.
5. Точки восстановления: создать вручную, изменить конфиг, восстановить точку → конфиг вернулся
   (для AOD — с учётом мягкой перезагрузки).
6. Экспорт JSON → импорт: изменить файл (схема 1) → preview показывает изменения → импорт
   применяет; повреждённый JSON/неизвестная схема отклоняются с сообщением.
7. Журнал: записи APPLY/ROLLBACK/SAFE_MODE/RESTART/IMPORT; «Очистить журнал» работает.

## 6. Обновление и hot reload

1. Собрать APK с versionCode 3 (или использовать текущий при обновлении с 1.x) → установить
   поверх → в логе `hot reload: old generation torn down` / `new generation installed`, suite
   переустановлены, включённые твики продолжили работать.
2. «Горячая перезагрузка» в Root-инструментах (если binder связан) → тот же результат по
   запросу.

## 7. Аварийное восстановление

- Если System UI циклически падает после включения твика: `adb shell su -c 'kill $(pidof
  com.android.systemui)'` (или перезагрузка) → приложение → «Откат» → «Отключить все твики»
  или «Безопасный режим». При недоступности UI: `adb shell su -c 'sed -i ...'` не нужен —
  достаточно `adb shell su -c '/data/adb/lspd/cli modules disable com.kolla.tweaks'` и
  перезагрузки: без модуля хуки не загружаются, а настройки остаются в приложении.
- Все Vector-твики также отключаются ключом `safe_mode=true` в remote preferences
  `kolla_settings` (можно выставить через приложение или CLI при необходимости).
