package dev.kdmn.mpvdroid

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.TypedValue
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import dev.kdmn.mpvdroid.core.ChannelBrowserRow
import dev.kdmn.mpvdroid.core.ChannelBrowserRows
import dev.kdmn.mpvdroid.core.DisplaySettings
import dev.kdmn.mpvdroid.core.GameRow
import dev.kdmn.mpvdroid.core.ProgrammeDisplay

/**
 * Flat adapter for the grouped channel browser.
 *
 * OK on a group header folds that group away or opens it again.
 * Channel rows carry their canonical mpv index in the row model; the Activity
 * maps the clicked/selected display position through [ChannelBrowserRows].
 */
class ChannelBrowserAdapter(
    private val context: Context,
) : BaseAdapter() {

    private var rows: ChannelBrowserRows = ChannelBrowserRows.EMPTY

    private var nowPlaying = -1

    /** What is on now, per canonical index; null hides the second line. */
    var programme: (Int) -> String? = { null }

    /** The badge beside a game: LIVE, or when it starts. */
    var status: (Int) -> Status? = { null }

    class Status(val text: String, val live: Boolean)

    var style: DisplaySettings = DisplaySettings()
        set(value) {
            field = value
            notifyDataSetChanged()
        }

    private var marked: Set<Int> = emptySet()

    fun submit(rows: ChannelBrowserRows, nowPlaying: Int, marked: Set<Int>) {
        this.marked = marked
        this.rows = rows
        this.nowPlaying = nowPlaying
        notifyDataSetChanged()
    }

    override fun getCount(): Int = rows.rows.size

    override fun getItem(position: Int): ChannelBrowserRow? = rows.rowAt(position)

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getViewTypeCount(): Int = VIEW_TYPE_COUNT

    override fun getItemViewType(position: Int): Int =
        if (rows.rowAt(position) is ChannelBrowserRow.GroupHeader ||
            rows.rowAt(position) is ChannelBrowserRow.FavoritesHeader ||
            rows.rowAt(position) is ChannelBrowserRow.FollowedHeader
        ) {
            VIEW_TYPE_HEADER
        } else {
            VIEW_TYPE_CHANNEL
        }

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = rows.rowAt(position)
        val view = convertView ?: inflate(parent, getItemViewType(position))
        val title = view as? TextView ?: view.findViewById(android.R.id.text1)
        val detail = view.findViewById<TextView?>(android.R.id.text2)

        title.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            (if (getItemViewType(position) == VIEW_TYPE_CHANNEL) {
                style.channelTextSp
            } else {
                style.headingTextSp
            })
                .toFloat(),
        )
        when (row) {
            is ChannelBrowserRow.GroupHeader -> {
                title.setTextColor(context.getColor(R.color.accent))
                val name = row.group ?: context.getString(R.string.groups_ungrouped)
                title.text = if (row.collapsed) "▸  $name  (${row.size})" else "▾  $name"
                view.minimumHeight = 0
                view.setPadding(view.paddingLeft, dp(style.spacing.rowPaddingDp * 2), view.paddingRight, dp(2))
            }
            is ChannelBrowserRow.FollowedHeader -> {
                title.setTextColor(context.getColor(R.color.follow))
                val name = context.getString(R.string.followed_teams)
                title.text = if (row.collapsed) "▸  $name  (${row.size})" else "▾  $name"
                view.minimumHeight = 0
                view.setPadding(view.paddingLeft, dp(style.spacing.rowPaddingDp * 2), view.paddingRight, dp(2))
            }
            is ChannelBrowserRow.FollowedChannel -> bindChannel(
                view, title, detail, row.canonicalIndex, row.label, false,
            )
            is ChannelBrowserRow.FavoritesHeader -> {
                title.setTextColor(context.getColor(R.color.accent))
                val name = context.getString(R.string.favorites)
                title.text = if (row.collapsed) "▸  $name  (${row.size})" else "▾  $name"
                view.minimumHeight = 0
                view.setPadding(view.paddingLeft, dp(style.spacing.rowPaddingDp * 2), view.paddingRight, dp(2))
            }
            is ChannelBrowserRow.Channel -> bindChannel(
                view, title, detail, row.canonicalIndex, row.label, row.canonicalIndex in marked,
            )
            is ChannelBrowserRow.FavoriteChannel -> bindChannel(
                view, title, detail, row.canonicalIndex,
                if (row.canonicalIndex != null) {
                    row.favorite.name
                } else {
                    context.getString(
                        R.string.favorite_elsewhere,
                        row.favorite.name,
                        sourceName(row.favorite.source),
                    )
                },
                false,
            )
            null -> title.text = ""
        }
        return view
    }

    private fun bindChannel(
        view: View,
        title: TextView,
        detail: TextView?,
        index: Int?,
        label: String,
        star: Boolean,
    ) {
        val playing = index == nowPlaying
        var name = GameRow.title(label)
        val badge = index?.takeIf { style.programme != ProgrammeDisplay.HIDDEN }?.let(status)
        val statusView = view.findViewById<TextView>(R.id.rowStatus)
        view.findViewById<View>(R.id.rowStatusBox).visibility = if (badge == null) View.GONE else View.VISIBLE
        statusView.text = badge?.text.orEmpty()
        statusView.setTextSize(TypedValue.COMPLEX_UNIT_SP, if (badge?.live == true) 11f else 15f)
        if (badge?.live == true) statusView.setBackgroundResource(R.drawable.live_badge) else statusView.background = null
        if (style.channelNumbers && index != null) name = "${index + 1}. $name"
        if (star) name = "★ $name"
        if (playing) name = context.getString(R.string.channels_now_playing, name)
        title.setTextColor(context.getColor(if (playing) R.color.accent else R.color.text))

        val now = index?.takeIf { style.programme != ProgrammeDisplay.HIDDEN }?.let(programme)
        val beside = now != null && style.programme == ProgrammeDisplay.SAME_LINE
        title.text = if (beside) withProgramme(name, now.orEmpty()) else name
        detail?.text = now
        detail?.setTextSize(TypedValue.COMPLEX_UNIT_SP, style.detailTextSp.toFloat())
        detail?.visibility = if (now == null || beside) View.GONE else View.VISIBLE

        view.minimumHeight = dp(style.spacing.minRowDp)
        val padding = dp(style.spacing.rowPaddingDp)
        view.setPadding(view.paddingLeft, padding, view.paddingRight, padding)
    }

    /** The programme follows the name, smaller and dimmed, on the same line. */
    private fun withProgramme(name: String, programme: String): CharSequence {
        val text = SpannableStringBuilder(name).append("   ")
        val start = text.length
        text.append(programme)
        val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        text.setSpan(ForegroundColorSpan(context.getColor(R.color.text_dim)), start, text.length, flags)
        text.setSpan(
            RelativeSizeSpan(style.detailTextSp.toFloat() / style.channelTextSp),
            start,
            text.length,
            flags,
        )
        return text
    }

    private fun sourceName(source: Int): String =
        if (source < SavedUrlStore.SOURCES) {
            context.getString(R.string.source_name, source + 1)
        } else {
            context.getString(R.string.source_all)
        }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun inflate(parent: ViewGroup, viewType: Int): View =
        LayoutInflater.from(context).inflate(
            if (viewType == VIEW_TYPE_HEADER) R.layout.item_group_header else R.layout.item_channel,
            parent,
            false,
        )

    private companion object {
        const val VIEW_TYPE_CHANNEL = 0
        const val VIEW_TYPE_HEADER = 1
        const val VIEW_TYPE_COUNT = 2
    }
}