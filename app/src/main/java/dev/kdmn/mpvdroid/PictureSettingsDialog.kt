package dev.kdmn.mpvdroid

import android.app.Activity
import android.app.AlertDialog

/**
 * Small native single-choice dialog used by the Picture settings rows.
 *
 * A dialog is used instead of a grid of mutually exclusive checkboxes: DPAD
 * focus moves through one list, exactly one option is checked, and the choice
 * is committed only after the dialog is dismissed. No raw values are shown.
 */
object PictureSettingsDialog {
    fun showChoice(
        activity: Activity,
        titleRes: Int,
        labels: List<String>,
        checkedIndex: Int,
        onChoose: (Int) -> Unit,
    ) {
        var chosen: Int? = null
        val dialog = AlertDialog.Builder(activity)
            .setTitle(titleRes)
            .setSingleChoiceItems(
                labels.toTypedArray(),
                checkedIndex.coerceIn(0, maxOf(labels.lastIndex, 0)),
            ) { choiceDialog, which ->
                chosen = which
                choiceDialog.dismiss()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        dialog.setOnDismissListener {
            chosen?.let(onChoose)
        }
        dialog.show()
    }
}