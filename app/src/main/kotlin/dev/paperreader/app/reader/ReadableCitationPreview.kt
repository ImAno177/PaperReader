package dev.paperreader.app.reader

import android.app.Activity
import android.view.View
import android.widget.TextView
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import dev.paperreader.app.R
import org.json.JSONTokener

internal fun readableCitationTextScript(anchor: String): String {
    require(isBibliographyAnchor(anchor))
    return """
        (() => {
          $READABLE_TEXT_FUNCTION
          const entry = document.getElementById('$anchor');
          if (!entry) return null;
          const text = readableText(entry);
          return text ? text.slice(0, $MAX_CITATION_PREVIEW_CHARS) : null;
        })()
    """.trimIndent()
}

internal fun readableCitationTextFromScriptResult(result: String?): String? {
    if (result.isNullOrBlank() || result == "null") return null
    val text = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull()
    return text?.trim()?.take(MAX_CITATION_PREVIEW_CHARS)?.takeIf { it.isNotEmpty() }
}

internal fun showReadableCitationPreview(activity: Activity, text: String, onGoToReference: () -> Unit) {
    val content = activity.layoutInflater.inflate(R.layout.sheet_readable_citation, null)
    val dialog = BottomSheetDialog(activity).apply { setContentView(content) }
    content.findViewById<TextView>(R.id.readable_citation_text).text = text
    content.findViewById<MaterialButton>(R.id.readable_citation_close).setOnClickListener { dialog.dismiss() }
    content.findViewById<MaterialButton>(R.id.readable_citation_go).setOnClickListener {
        dialog.dismiss()
        onGoToReference()
    }
    dialog.setOnShowListener { content.findViewById<View>(R.id.readable_citation_text).requestFocus() }
    dialog.show()
}

private const val MAX_CITATION_PREVIEW_CHARS = 1500

internal const val READABLE_TEXT_FUNCTION = """const readableText = element => {
        if (!element) return '';
        const copy = element.cloneNode(true);
        copy.querySelectorAll('annotation, annotation-xml').forEach(node => node.remove());
        return (copy.textContent || '').replace(/\s+/g, ' ').trim();
      };"""
