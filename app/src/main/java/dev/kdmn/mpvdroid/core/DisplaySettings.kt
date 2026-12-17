package dev.kdmn.mpvdroid.core

/** Row height of the channel list. */
enum class ListSpacing(
    val label: String,
    val rowPaddingDp: Int,
    val minRowDp: Int,
    val dividerDp: Int,
) {
    COMPACT("Compact", 2, 0, 1),
    NORMAL("Normal", 4, 44, 3),
    ROOMY("Roomy", 6, 64, 6),
}

/** Where the programme that is on now appears in the channel list. */
enum class ProgrammeDisplay(val label: String) {
    SAME_LINE("Beside the channel name"),
    SECOND_LINE("Under the channel name"),
    HIDDEN("Hidden"),
}

enum class PanelSide(val label: String) {
    RIGHT("Right"),
    LEFT("Left"),
}

/** Layout and text choices for the app's own screens. */
data class DisplaySettings(
    val channelTextSp: Int = 18,
    val spacing: ListSpacing = ListSpacing.COMPACT,
    val programme: ProgrammeDisplay = ProgrammeDisplay.SAME_LINE,
    val channelNumbers: Boolean = false,
    val panelWidthPercent: Int = 42,
    val panelSide: PanelSide = PanelSide.RIGHT,
    val panelOpacityPercent: Int = 90,
    /** 0 turns the channel name pop-up off. */
    val bannerSeconds: Int = 3,
    val controlsSeconds: Int = 5,
) {
    val detailTextSp: Int get() = (channelTextSp - 4).coerceAtLeast(11)

    val headingTextSp: Int get() = (channelTextSp - 3).coerceAtLeast(12)

    companion object {
        val TEXT_SIZES = listOf(14, 16, 18, 20, 22, 24, 28)
        val PANEL_WIDTHS = listOf(35, 42, 50, 60)
        val PANEL_OPACITIES = listOf(60, 75, 90, 100)
        val BANNER_SECONDS = listOf(0, 2, 3, 5, 8)
        val CONTROLS_SECONDS = listOf(3, 5, 10, 20)
    }
}
