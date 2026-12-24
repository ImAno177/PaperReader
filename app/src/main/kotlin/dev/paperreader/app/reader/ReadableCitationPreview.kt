package dev.paperreader.app.reader

import android.app.Activity
import android.app.Dialog
import android.view.View
import android.widget.TextView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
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
          return text ? text.slice(0, ${MAX_CITATION_PREVIEW_CHARS + 1}) : null;
        })()
    """.trimIndent()
}

internal fun readableCitationTextFromScriptResult(result: String?): String? {
    if (result.isNullOrBlank() || result == "null") return null
    val text = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull()
    return text?.trim()?.clipWithEllipsis(MAX_CITATION_PREVIEW_CHARS)?.takeIf { it.isNotEmpty() }
}

internal fun showReadableCitationPreview(activity: Activity, text: String, onGoToReference: () -> Unit): Dialog {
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
    return dialog
}

internal fun <T : Dialog> T.dismissOnDestroy(owner: LifecycleOwner, onDismissed: () -> Unit = {}): T = apply {
    val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_DESTROY) dismiss() }
    owner.lifecycle.addObserver(observer)
    setOnDismissListener {
        owner.lifecycle.removeObserver(observer)
        onDismissed()
    }
}

internal fun String.clipWithEllipsis(max: Int): String =
    if (length <= max) this else take(max - 1).trimEnd() + "\u2026"

private const val MAX_CITATION_PREVIEW_CHARS = 1500

internal const val READABLE_TEXT_FUNCTION = """const readableText = element => {
        if (!element) return '';
        const copy = element.cloneNode(true);
        copy.querySelectorAll('annotation, annotation-xml').forEach(node => node.remove());
        return (copy.textContent || '').replace(/\s+/g, ' ').trim();
      };"""
