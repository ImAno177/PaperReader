package dev.paperreader.app.reader

import android.content.Context
import android.net.Uri
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.lifecycleScope
import dev.paperreader.app.R
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class PdfReaderContentsController(
    private val activity: AppCompatActivity,
    private val contentUri: Uri,
    private val onJumpToPage: (Int) -> Unit,
) {
    private var outline: PdfOutline? = null
    private var outlineJob: Job? = null
    private var dialog: AlertDialog? = null
    private var loadingDialog: AlertDialog? = null

    fun showContents() {
        if (activity.isFinishing) return
        dialog?.dismiss()
        val current = outline ?: return showLoadingThenContents()
        val messageId = when (current) {
            PdfOutline.Absent -> R.string.reader_contents_absent
            PdfOutline.Unreadable -> R.string.reader_contents_unreadable
            is PdfOutline.Available -> return showEntries(flattenPdfOutline(current.nodes))
        }
        showMessage(messageId)
    }

    private fun showLoadingThenContents() {
        loadingDialog = showMessage(R.string.reader_contents_loading)
        if (outlineJob != null) return
        outlineJob = activity.lifecycleScope.launch {
            outline = loadPdfOutline(activity, contentUri)
            if (loadingDialog === dialog && dialog?.isShowing == true) showContents()
        }
    }

    private fun showMessage(messageId: Int): AlertDialog = AlertDialog.Builder(activity)
        .setTitle(R.string.reader_contents_title)
        .setMessage(messageId)
        .setPositiveButton(R.string.reader_close, null)
        .show()
        .also { dialog = it }

    fun showPageLayout(current: PdfPageLayout, onSelected: (PdfPageLayout) -> Unit) {
        if (activity.isFinishing) return
        dialog?.dismiss()
        val layouts = PdfPageLayout.entries
        val labels = arrayOf(
            activity.getString(R.string.reader_page_layout_single),
            activity.getString(R.string.reader_page_layout_two),
        )
        dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.reader_page_layout_title)
            .setSingleChoiceItems(labels, layouts.indexOf(current)) { choice, which ->
                onSelected(layouts[which])
                choice.dismiss()
            }
            .setNegativeButton(R.string.reader_close, null)
            .show()
    }

    fun dismiss() {
        dialog?.dismiss()
        dialog = null
    }

    private fun showEntries(rows: List<PdfOutlineRow>) {
        dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.reader_contents_title)
            .setNegativeButton(R.string.reader_close, null)
            .setAdapter(PdfOutlineAdapter(activity, rows)) { _, which ->
                rows[which].pageIndex?.let(onJumpToPage)
            }
            .show()
    }

    private class PdfOutlineAdapter(
        private val context: Context,
        private val rows: List<PdfOutlineRow>,
    ) : BaseAdapter() {
        private val density = context.resources.displayMetrics.density
        private val indent = (OUTLINE_INDENT_DP * density).toInt()

        override fun getCount(): Int = rows.size

        override fun getItem(position: Int): PdfOutlineRow = rows[position]

        override fun getItemId(position: Int): Long = position.toLong()

        override fun isEnabled(position: Int): Boolean = rows[position].pageIndex != null

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val row = rows[position]
            val view = convertView as? TextView ?: TextView(context).also { textView ->
                TextViewCompat.setTextAppearance(textView, android.R.style.TextAppearance_Material_Body1)
                textView.gravity = Gravity.CENTER_VERTICAL
                textView.minHeight = (MIN_ROW_HEIGHT_DP * density).toInt()
            }
            val title = row.title.ifEmpty { context.getString(R.string.reader_contents_untitled) }
            view.text = row.pageIndex?.let { context.getString(R.string.reader_contents_entry, title, it + 1) }
                ?: context.getString(R.string.reader_contents_unlinked, title)
            view.setPadding(indent + row.depth * indent, 0, indent, 0)
            view.alpha = if (row.pageIndex != null) 1f else DISABLED_ALPHA
            return view
        }

        private companion object {
            const val OUTLINE_INDENT_DP = 16
            const val MIN_ROW_HEIGHT_DP = 48
            const val DISABLED_ALPHA = 0.5f
        }
    }
}
