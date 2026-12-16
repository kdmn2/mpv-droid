package dev.kdmn.mpvdroid

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import dev.kdmn.mpvdroid.core.ChannelBrowserRow
import dev.kdmn.mpvdroid.core.ChannelBrowserRows

/**
 * Flat adapter for the grouped channel browser.
 *
 * Group headers are non-selectable rows, so DPAD/OK can never select a header.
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

    fun submit(rows: ChannelBrowserRows, nowPlaying: Int) {
        this.rows = rows
        this.nowPlaying = nowPlaying
        notifyDataSetChanged()
    }

    override fun getCount(): Int = rows.rows.size

    override fun getItem(position: Int): ChannelBrowserRow? = rows.rowAt(position)

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getViewTypeCount(): Int = VIEW_TYPE_COUNT

    override fun getItemViewType(position: Int): Int =
        if (rows.rowAt(position) is ChannelBrowserRow.GroupHeader) {
            VIEW_TYPE_HEADER
        } else {
            VIEW_TYPE_CHANNEL
        }

    override fun areAllItemsEnabled(): Boolean = false

    override fun isEnabled(position: Int): Boolean =
        rows.rowAt(position) is ChannelBrowserRow.Channel

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = rows.rowAt(position)
        val view = convertView ?: inflate(parent, getItemViewType(position))
        val title = view as? TextView ?: view.findViewById(android.R.id.text1)
        val detail = view.findViewById<TextView?>(android.R.id.text2)

        when (row) {
            is ChannelBrowserRow.GroupHeader -> {
                title.text = row.group ?: context.getString(R.string.groups_ungrouped)
            }
            is ChannelBrowserRow.Channel -> {
                val playing = row.canonicalIndex == nowPlaying
                title.text = if (playing) {
                    context.getString(R.string.channels_now_playing, row.label)
                } else {
                    row.label
                }
                title.setTextColor(
                    context.getColor(if (playing) R.color.accent else R.color.text),
                )
                val now = programme(row.canonicalIndex)
                detail?.text = now
                detail?.visibility = if (now == null) View.GONE else View.VISIBLE
            }
            null -> title.text = ""
        }
        return view
    }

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