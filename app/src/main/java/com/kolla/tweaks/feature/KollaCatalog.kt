package com.kolla.tweaks.feature

/** Where a tweak is executed. */
enum class Backend { ROOT, VECTOR }

/** Risk shown on cards and confirmation dialogs. */
enum class Risk { LOW, MEDIUM, HIGH }

/** What has to happen before a change becomes effective on the device. */
enum class RestartTarget(val label: String) {
    NONE(""),
    SYSTEM_UI("System UI"),
    GAMECUBE("GameCube"),
    SOFT_REBOOT("мягкая перезагрузка"),
}

/** Category metadata; icons/tints are resolved in the UI layer by [id]. */
data class CategorySpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val order: Int,
    val groups: List<String>,
)

sealed interface OptionSpec {
    val key: String
    val title: String
    val description: String?

    data class Toggle(
        override val key: String,
        override val title: String,
        override val description: String? = null,
        val default: Boolean,
    ) : OptionSpec

    data class SliderInt(
        override val key: String,
        override val title: String,
        override val description: String? = null,
        val default: Int,
        val min: Int,
        val max: Int,
        val step: Int = 1,
        val unit: String = "",
    ) : OptionSpec
}

/**
 * One tweak of the catalog. Everything the UI and the engine need to describe and execute a
 * tweak is declared here. Adding a feature = add an id in [FeatureIds], a spec here, a handler in
 * the manager (`core/handlers`) and, for Vector features, a suite in `xposed/suites` +
 * `xposed/FeatureCatalog`.
 */
data class FeatureSpec(
    val id: String,
    val categoryId: String,
    val group: String,
    val title: String,
    val summary: String,
    val description: String,
    val backends: Set<Backend>,
    val risk: Risk,
    val options: List<OptionSpec> = emptyList(),
    val requiredScopes: List<String> = emptyList(),
    val restart: RestartTarget = RestartTarget.NONE,
    /** True only for tweaks actually verified on the target device (iQOO Neo10, OriginOS 7). */
    val verifiedOnDevice: Boolean = false,
    val sourceNote: String,
    val keywords: List<String> = emptyList(),
) {
    val requiresRoot: Boolean get() = Backend.ROOT in backends
    val requiresVector: Boolean get() = Backend.VECTOR in backends
    val optionDefaults: TweakConfig
        get() = TweakConfig(
            booleans = options.filterIsInstance<OptionSpec.Toggle>().associate { it.key to it.default },
            ints = options.filterIsInstance<OptionSpec.SliderInt>().associate { it.key to it.default },
        )
}

object KollaCatalog {
    const val CAT_SYSTEM_UI = "system_ui"
    const val CAT_ISLAND = "island"
    const val CAT_LOCK_AOD = "lock_aod"
    const val CAT_LAUNCHER_GLASS = "launcher_glass"
    const val CAT_GAMES = "games"

    /** Device build the catalog is curated for. */
    const val TARGET_DEVICE = "iQOO Neo10 (PD2425)"
    const val TARGET_OS = "OriginOS 7 · Android 17"
    const val TARGET_BUILD = "PD2425_A_17.2.15.3.W10"

    /** Union of every scope the implemented Vector features need, in display order. */
    val RECOMMENDED_SCOPES: List<String> = listOf(
        "com.android.systemui",
        "com.vivo.gamecube",
    )

    val categories: List<CategorySpec> = listOf(
        CategorySpec(
            id = CAT_SYSTEM_UI,
            title = "Xposed и System UI",
            subtitle = "Шторка, звонки, уведомления",
            order = 0,
            groups = listOf("Шторка и уведомления", "Звонки и уведомления"),
        ),
        CategorySpec(
            id = CAT_ISLAND,
            title = "Остров и статус-бар",
            subtitle = "Статус-бар и индикаторы",
            order = 1,
            groups = listOf("Статус-бар"),
        ),
        CategorySpec(
            id = CAT_LOCK_AOD,
            title = "Экран блокировки и AOD",
            subtitle = "Fullscreen AOD и экран блокировки",
            order = 2,
            groups = listOf("Always-On Display"),
        ),
        CategorySpec(
            id = CAT_LAUNCHER_GLASS,
            title = "Лаунчер и стекло",
            subtitle = "Стекло, иконки, лаунчер",
            order = 3,
            groups = listOf("Стекло", "Лаунчер", "Иконки"),
        ),
        CategorySpec(
            id = CAT_GAMES,
            title = "Игры и GameCube",
            subtitle = "Панель производительности",
            order = 4,
            groups = listOf("Панель производительности"),
        ),
    )

    val features: List<FeatureSpec> = listOf(
        FeatureSpec(
            id = FeatureIds.FULLSCREEN_AOD,
            categoryId = CAT_LOCK_AOD,
            group = "Always-On Display",
            title = "Fullscreen AOD",
            summary = "Полноэкранный Always-On Display на экране блокировки",
            description = "Включает полноэкранный Always-On Display: системную настройку full_screen_aod_enabled и свойство ro.vivo.keyguard_full_aod.enable, которое OriginOS читает при старте system_server. После включения Android мягко перезагружается за 20–40 секунд, Root и выданные права сохраняются. Откат сразу возвращает настройки; свойство сбросится только после полной перезагрузки устройства.",
            backends = setOf(Backend.ROOT),
            risk = Risk.MEDIUM,
            restart = RestartTarget.SOFT_REBOOT,
            verifiedOnDevice = true,
            sourceNote = "Kolla Tweaks · проверено на iQOO Neo10 (OriginOS 7)",
            keywords = listOf("aod", "always-on", "экран блокировки", "fullscreen", "doze", "локскрин"),
        ),
        FeatureSpec(
            id = FeatureIds.NOTIF_GAP_FIX,
            categoryId = CAT_SYSTEM_UI,
            group = "Шторка и уведомления",
            title = "Зазор под виджетом в шторке",
            summary = "Убирает пустое место под медиа-виджетом 4×2 в центре уведомлений",
            description = "OriginOS оставляет лишний вертикальный зазор под карточкой Mix Widget / Media в шторке уведомлений. Твик пересчитывает высоту карточки после расчёта раскладки и сдвигает следующие уведомления вверх. Меняет только раскладку шторки, содержимое уведомлений не затрагивается.",
            backends = setOf(Backend.VECTOR),
            risk = Risk.MEDIUM,
            requiredScopes = listOf("com.android.systemui"),
            restart = RestartTarget.SYSTEM_UI,
            sourceNote = "OriginHooks · ветка OriginOS 7",
            keywords = listOf("шторка", "уведомления", "виджет", "media", "gap", "зазор", "mix widget"),
        ),
        FeatureSpec(
            id = FeatureIds.COMPACT_CALL_BANNER,
            categoryId = CAT_SYSTEM_UI,
            group = "Звонки и уведомления",
            title = "Компактный баннер звонка",
            summary = "Входящие вызовы показываются компактным баннером сверху, а не на весь экран",
            description = "Когда экран включён и разблокирован, входящие VoIP- и обычные звонки появляются как компактный Heads-Up баннер, как в AOSP. Поддерживается конвейер OriginOS 7 (Android 17) и запасные пути Android 15/16. Свайп скрывает баннер, не удаляя уведомление; всплывающее окно звонка больше не перекрывает приложение.",
            backends = setOf(Backend.VECTOR),
            risk = Risk.MEDIUM,
            options = listOf(
                OptionSpec.Toggle(
                    key = OptionKeys.CALL_BANNER_ALL_APPS,
                    title = "Применять ко всем приложениям",
                    description = "Если выключено, компактный режим включается только для приложений-мессенджеров.",
                    default = true,
                ),
            ),
            requiredScopes = listOf("com.android.systemui"),
            restart = RestartTarget.SYSTEM_UI,
            sourceNote = "OriginHooks · ветка OriginOS 7",
            keywords = listOf("звонок", "вызов", "баннер", "heads-up", "voip", "мессенджер", "telegram", "whatsapp"),
        ),
        FeatureSpec(
            id = FeatureIds.DUAL_SIM_SIGNAL_STACK,
            categoryId = CAT_ISLAND,
            group = "Статус-бар",
            title = "Стопка Dual SIM в статус-баре",
            summary = "Две SIM в одной компактной стопке: шкала сигнала и тип сети рядом",
            description = "Перестраивает индикаторы двух SIM в статус-баре: шкалы сигнала выстраиваются в компактную стопку, а тип сети (4G/5G) можно скрыть или уменьшить. Использует ветку OriginOS 7 (VivoMobileSignal.setLevel, 3 аргумента) с запасными путями Android 15/16.",
            backends = setOf(Backend.VECTOR),
            risk = Risk.MEDIUM,
            options = listOf(
                OptionSpec.Toggle(
                    key = OptionKeys.SIGNAL_STACK_HIDE_TYPE,
                    title = "Скрыть тип сети (4G/5G)",
                    description = "Оставить только шкалу сигнала в стопке.",
                    default = false,
                ),
                OptionSpec.SliderInt(
                    key = OptionKeys.SIGNAL_STACK_TYPE_SCALE,
                    title = "Размер индикатора сети",
                    description = "Масштаб значка 4G/5G рядом со шкалой сигнала.",
                    default = 100,
                    min = 80,
                    max = 120,
                    step = 5,
                    unit = "%",
                ),
            ),
            requiredScopes = listOf("com.android.systemui"),
            restart = RestartTarget.SYSTEM_UI,
            sourceNote = "OriginHooks · ветка OriginOS 7",
            keywords = listOf("dual sim", "сигнал", "статус-бар", "5g", "4g", "sim", "сеть"),
        ),
        FeatureSpec(
            id = FeatureIds.GAMECUBE_PANEL_TEMPS,
            categoryId = CAT_GAMES,
            group = "Панель производительности",
            title = "Температуры в панели GameCube",
            summary = "Показывает температуру CPU и батареи в панели производительности GameCube",
            description = "Вставляет строку с температурой процессора и аккумулятора под переключателем режимов в панели производительности GameCube. Если разметка GameCube на вашей сборке отличается, панель остаётся без изменений, а причина пишется в лог модуля.",
            backends = setOf(Backend.VECTOR),
            risk = Risk.LOW,
            requiredScopes = listOf("com.vivo.gamecube"),
            restart = RestartTarget.GAMECUBE,
            sourceNote = "OriginHooks · ветка OriginOS 7",
            keywords = listOf("gamecube", "игры", "температура", "cpu", "батарея", "производительность", "нагрев"),
        ),
        FeatureSpec(
            id = FeatureIds.GAMECUBE_PERF_STATS,
            categoryId = CAT_GAMES,
            group = "Панель производительности",
            title = "Статистика сессии в GameCube",
            summary = "FPS, пинг, батарея и память в реальном времени во время игры",
            description = "Добавляет в панель GameCube живую статистику игровой сессии: график FPS и агрегаты (средний, минимум, 1% low), пинг и джиттер, ток батареи с прогнозом разряда, память игры и свободную память устройства. Сэмплер работает только внутри процесса GameCube (раз в секунду) и останавливается при выключении твика.",
            backends = setOf(Backend.VECTOR),
            risk = Risk.LOW,
            requiredScopes = listOf("com.vivo.gamecube"),
            restart = RestartTarget.GAMECUBE,
            sourceNote = "OriginHooks · ветка OriginOS 7",
            keywords = listOf("gamecube", "игры", "fps", "пинг", "ping", "батарея", "память", "статистика", "производительность"),
        ),
    )

    private val byId: Map<String, FeatureSpec> = features.associateBy { it.id }

    fun feature(id: String): FeatureSpec? = byId[id]

    fun featureOrThrow(id: String): FeatureSpec =
        byId[id] ?: error("Unknown feature id: $id")

    fun category(id: String): CategorySpec? = categories.firstOrNull { it.id == id }

    fun featuresIn(categoryId: String): List<FeatureSpec> = features.filter { it.categoryId == categoryId }

    fun requiredScopes(featureId: String): List<String> =
        feature(featureId)?.requiredScopes.orEmpty()
}
