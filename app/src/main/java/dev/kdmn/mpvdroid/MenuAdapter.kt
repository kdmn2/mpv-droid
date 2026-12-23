package dev.kdmn.mpvdroid

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
import android.widget.TextView

/** One line of the playback menu; a [header] names a section and cannot be chosen. */
class MenuRow(
    val label: String,
    val action: (() -> Unit)?,
    val icon: Int = 0,
    val value: String? = null,
    val header: Boolean = false,
) {
    constructor(label: String, onChoose: () -> Unit) : this(label, onChoose, 0)

    override fun toString(): String = label
}

class MenuAdapter(context: Context) : ArrayAdapter<MenuRow>(context, R.layout.item_menu, mutableListOf()) {
    override fun getViewTypeCount(): Int = 2

    override fun getItemViewType(position: Int): Int = if (getItem(position)?.header == true) 1 else 0

    override fun areAllItemsEnabled(): Boolean = false

    override fun isEnabled(position: Int): Boolean = getItem(position)?.header != true

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val row = getItem(position)
        val header = row?.header == true
        val view = convertView ?: LayoutInflater.from(context).inflate(
            if (header) R.layout.item_menu_header else R.layout.item_menu,
            parent,
            false,
        )
        view.findViewById<TextView>(android.R.id.text1).text = row?.label.orEmpty()
        if (!header) {
            val icon = view.findViewById<ImageView>(R.id.menuIcon)
            val image = row?.icon ?: 0
            if (image != 0) icon.setImageResource(image) else icon.setImageDrawable(null)
            icon.visibility = if (image != 0) View.VISIBLE else View.GONE
            val value = view.findViewById<TextView>(R.id.menuValue)
            value.text = row?.value.orEmpty()
            value.visibility = if (row?.value == null) View.GONE else View.VISIBLE
        }
        return view
    }
}
