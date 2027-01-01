package dev.paperreader.app.reader

import android.app.Dialog
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import dev.paperreader.app.R
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal data class ReadableFigureEntry(val anchor: String, val caption: String)

internal fun readableFigureListScript(): String = """
    (() => {
      $READABLE_TEXT_FUNCTION
      const entries = [];
      const selector = 'figure[id], table[id]';
      for (const item of document.querySelectorAll(selector)) {
        if (entries.length >= $MAX_FIGURE_ENTRIES) break;
        if (item.parentElement && item.parentElement.closest(selector)) continue;
        const caption = item.querySelector(':scope > figcaption, :scope > caption');
        const text = readableText(caption);
        if (text) entries.push({ id: item.id, caption: text.slice(0, ${MAX_FIGURE_CAPTION_CHARS + 1}) });
      }
      return entries;
    })()
""".trimIndent()

internal fun readableFigureEntriesFromScriptResult(result: String?): List<ReadableFigureEntry> {
    val array = result?.let { runCatching { JSONTokener(it).nextValue() as? JSONArray }.getOrNull() } ?: return emptyList()
    return (0 until minOf(array.length(), MAX_FIGURE_ENTRIES)).mapNotNull { index ->
        val entry = array.opt(index) as? JSONObject ?: return@mapNotNull null
        val anchor = entry.optString("id")
        val caption = entry.optString("caption").trim().clipWithEllipsis(MAX_FIGURE_CAPTION_CHARS)
        ReadableFigureEntry(anchor, caption).takeIf { anchor.matches(SAFE_READER_ELEMENT_ID) && caption.isNotEmpty() }
    }.distinctBy { it.anchor }
}

internal fun AppCompatActivity.showReadableFigureList(
    entries: List<ReadableFigureEntry>,
    onSelected: (ReadableFigureEntry) -> Unit,
): Dialog? {
    if (entries.isEmpty()) {
        Toast.makeText(this, R.string.readable_reader_figures_empty, Toast.LENGTH_SHORT).show()
        return null
    }
    return AlertDialog.Builder(this)
        .setTitle(R.string.readable_reader_figures)
        .setItems(entries.map { it.caption }.toTypedArray()) { dialog, index ->
            onSelected(entries[index])
            dialog.dismiss()
        }
        .setNegativeButton(R.string.cancel, null)
        .show()
}

private const val MAX_FIGURE_ENTRIES = 200
private const val MAX_FIGURE_CAPTION_CHARS = 160
