package com.edith.laqatat

/** An AR mask drawn on top of the camera preview by [MaskView]. */
enum class MaskKind { NONE, DOG, GLASSES, CROWN, HEARTS, FIRE }

/**
 * One selectable look. Everything is a plain parameter set that the fragment
 * shader reads as uniforms, so adding a filter is a matter of adding a row here.
 */
data class FilterSpec(
    val id: String,
    val label: String,
    val sat: Float = 1f,
    val contrast: Float = 1f,
    val bright: Float = 0f,
    val tintR: Float = 1f,
    val tintG: Float = 1f,
    val tintB: Float = 1f,
    val mono: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val smooth: Float = 0f,
    val blurBg: Float = 0f,
    val toon: Float = 0f,
    val edge: Float = 0f,
    val thermal: Float = 0f,
    val neon: Float = 0f,
    val eye: Float = 0f,
    val slim: Float = 0f,
    val mask: MaskKind = MaskKind.NONE,
    val reactive: Boolean = false
)

object Filters {

    val all: List<FilterSpec> = listOf(
        FilterSpec(id = "none", label = "بدون"),
        FilterSpec(
            id = "warm", label = "دافئ",
            sat = 1.12f, contrast = 1.04f, bright = 0.03f,
            tintR = 1.09f, tintG = 1.0f, tintB = 0.90f
        ),
        FilterSpec(
            id = "cool", label = "بارد",
            sat = 1.05f, contrast = 1.06f,
            tintR = 0.92f, tintG = 1.0f, tintB = 1.12f
        ),
        FilterSpec(id = "mono", label = "أبيض وأسود", mono = 1f, contrast = 1.18f),
        FilterSpec(
            id = "film", label = "فيلم",
            sat = 0.86f, contrast = 1.12f, vignette = 0.55f, grain = 0.5f,
            tintR = 1.06f, tintG = 1.0f, tintB = 0.94f
        ),
        FilterSpec(id = "smooth", label = "تنعيم", smooth = 0.85f, bright = 0.04f, sat = 1.06f),
        FilterSpec(
            id = "glow", label = "تفتيح",
            smooth = 0.6f, bright = 0.11f, sat = 1.12f, contrast = 0.97f,
            tintR = 1.04f, tintG = 1.0f, tintB = 0.96f
        ),
        FilterSpec(id = "eyes", label = "عيون كبيرة", eye = 0.85f, smooth = 0.25f),
        FilterSpec(id = "slim", label = "وش أنحف", slim = 0.85f, smooth = 0.2f),
        FilterSpec(id = "blur", label = "بلر خلفية", blurBg = 1f, smooth = 0.35f),
        FilterSpec(id = "comic", label = "كوميك", toon = 1f, edge = 0.85f, sat = 1.35f, contrast = 1.1f),
        FilterSpec(id = "ink", label = "حبر", mono = 1f, edge = 1f, contrast = 1.45f, bright = 0.06f),
        FilterSpec(id = "neon", label = "نيون", neon = 1f, contrast = 1.1f),
        FilterSpec(id = "thermal", label = "حراري", thermal = 1f),
        FilterSpec(id = "pop", label = "بوب آرت", sat = 1.9f, contrast = 1.4f, toon = 0.6f),
        FilterSpec(id = "dog", label = "كلب", mask = MaskKind.DOG),
        FilterSpec(id = "glasses", label = "نظارة", mask = MaskKind.GLASSES),
        FilterSpec(id = "crown", label = "تاج", mask = MaskKind.CROWN),
        FilterSpec(id = "hearts", label = "قلوب", mask = MaskKind.HEARTS, reactive = true),
        FilterSpec(id = "fire", label = "نار", mask = MaskKind.FIRE, reactive = true)
    )

    fun byId(id: String): FilterSpec = all.firstOrNull { it.id == id } ?: all[0]
}
