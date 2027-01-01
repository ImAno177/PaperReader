package dev.paperreader.app.reader

import android.text.InputFilter
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.Toolbar
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import dev.paperreader.app.PaperReaderApplication
import dev.paperreader.app.R
import dev.paperreader.logic.PaperReaderLogic
import dev.paperreader.logic.domain.Annotation
import dev.paperreader.logic.domain.AnnotationSelection
import dev.paperreader.logic.domain.MAX_ANNOTATION_NOTE_LENGTH
import dev.paperreader.logic.domain.WorkId
import dev.paperreader.logic.domain.repository.RemoveAnnotationResult
import dev.paperreader.logic.domain.repository.RestoreAnnotationResult
import dev.paperreader.logic.domain.repository.SaveAnnotationResult
import dev.paperreader.logic.domain.repository.UpdateAnnotationNoteResult
import dev.paperreader.logic.reader.ReadablePaperDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ReadablePaperAnnotationController(
    private val activity: AppCompatActivity,
    private val toolbar: Toolbar,
    private val webView: ReadablePaperWebView,
    private val workId: () -> WorkId,
    private val document: () -> ReadablePaperDocument?,
    private val documentLoaded: () -> Boolean,
    private val jumpWithReturn: (scroll: ((Boolean) -> Unit) -> Unit, onResult: (Boolean) -> Unit) -> Unit,
    private val logic: () -> PaperReaderLogic = {
        (activity.application as PaperReaderApplication).logic
    },
) {
    private var annotationJob: Job? = null
    private var currentAnnotations: List<Annotation> = emptyList()
    private var pendingJumpId: String? =
        readableAnnotationJumpId(activity.intent?.getStringExtra(READABLE_EXTRA_ANNOTATION_ID))

    fun annotations(): List<Annotation> = currentAnnotations

    suspend fun loadInitial(document: ReadablePaperDocument): List<Annotation> {
        currentAnnotations = try {
            withContext(Dispatchers.IO) {
                logic().useCases.observeAnnotations.subscribe(workId(), document.documentSha256).first()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            toast(R.string.readable_reader_annotation_load_failed, Toast.LENGTH_LONG)
            emptyList()
        }
        updateMenu()
        return currentAnnotations
    }

    fun reset() {
        annotationJob?.cancel()
        annotationJob = null
        currentAnnotations = emptyList()
        updateMenu()
    }

    fun cancel() {
        annotationJob?.cancel()
        annotationJob = null
    }

    fun observe(document: ReadablePaperDocument) {
        annotationJob?.cancel()
        annotationJob = activity.lifecycleScope.launch {
            try {
                logic().useCases.observeAnnotations
                    .subscribe(workId(), document.documentSha256)
                    .collectLatest { annotations ->
                        if (this@ReadablePaperAnnotationController.document()?.documentSha256 != document.documentSha256) {
                            return@collectLatest
                        }
                        val anchorsChanged = !currentAnnotations.hasSameRenderedAnchors(annotations)
                        currentAnnotations = annotations
                        updateMenu()
                        if (documentLoaded() && anchorsChanged) webView.applyAnnotations(annotations)
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                toast(R.string.readable_reader_annotation_load_failed, Toast.LENGTH_LONG)
            }
        }
        if (pendingJumpId != null) webView.post { jumpToPendingAnnotation() }
    }

    private fun jumpToPendingAnnotation() {
        val id = pendingJumpId ?: return
        pendingJumpId = null
        activity.intent?.removeExtra(READABLE_EXTRA_ANNOTATION_ID)
        if (activity.isDestroyed || !documentLoaded()) return
        jumpWithReturn({ onResult -> webView.scrollToAnnotation(id, onResult) }) { found ->
            if (!found) toast(R.string.readable_reader_annotation_anchor_missing, Toast.LENGTH_LONG)
        }
    }

    fun captureSelection() = captureReadableSelection(forSharing = false) { saveHighlights(it.parts) }

    fun shareSelection() = captureReadableSelection(forSharing = true) { shareQuote(it.quote) }

    private fun captureReadableSelection(
        forSharing: Boolean,
        onReady: (ReadableSelectionResult.Ready) -> Unit,
    ) {
        if (!documentLoaded()) return
        webView.captureTextSelection(forSharing) { result ->
            when (result) {
                is ReadableSelectionResult.Ready -> {
                    webView.clearTextSelection()
                    onReady(result)
                }
                is ReadableSelectionResult.Unavailable -> toast(
                    when (result.reason) {
                        ReadableSelectionFailure.EMPTY -> R.string.readable_reader_annotation_select_text
                        ReadableSelectionFailure.TOO_LONG -> R.string.readable_reader_annotation_too_long
                        ReadableSelectionFailure.INVALID -> R.string.readable_reader_annotation_invalid_selection
                    },
                    Toast.LENGTH_LONG,
                )
            }
        }
    }

    private fun shareQuote(quote: String) {
        val current = document() ?: return
        activity.lifecycleScope.launch {
            val work = try {
                withContext(Dispatchers.IO) { logic().useCases.getPaper.await(workId())?.work }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            val text = readableQuoteShareText(
                quote = quote,
                citation = readableQuoteCitation(work, current.title),
                etAl = activity.getString(R.string.readable_reader_share_quote_et_al),
            )
            if (text == null) {
                toast(R.string.readable_reader_annotation_select_text, Toast.LENGTH_LONG)
            } else {
                activity.startReadableQuoteShare(text)
            }
        }
    }

    fun openAnnotation(id: String) {
        val annotation = currentAnnotations.firstOrNull { it.id == id }
        if (annotation == null) toast(R.string.readable_reader_annotation_missing, Toast.LENGTH_LONG)
        else showEditEditor(annotation)
    }

    fun showAnnotations() {
        if (!documentLoaded()) return
        val listed = currentAnnotations.toList()
        if (listed.isEmpty()) {
            MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.readable_reader_annotations_empty_title)
                .setMessage(R.string.readable_reader_annotations_empty_body)
                .setPositiveButton(R.string.close, null)
                .show()
            return
        }
        MaterialAlertDialogBuilder(activity)
            .setTitle(activity.getString(R.string.readable_reader_annotations_count, listed.size))
            .setItems(listed.map { readableAnnotationLabel(it.quoteExact, it.note) }.toTypedArray()) { dialog, index ->
                val annotation = listed[index]
                dialog.dismiss()
                jumpWithReturn({ onResult -> webView.scrollToAnnotation(annotation.id, onResult) }) { found ->
                    if (found) openAnnotation(annotation.id)
                    else toast(R.string.readable_reader_annotation_anchor_missing, Toast.LENGTH_LONG)
                }
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    fun updateMenu() {
        val item = toolbar.menu.findItem(R.id.action_readable_annotations) ?: return
        item.isEnabled = document() != null
        item.title = if (currentAnnotations.isEmpty()) {
            activity.getString(R.string.readable_reader_annotations)
        } else {
            activity.getString(R.string.readable_reader_annotations_count, currentAnnotations.size)
        }
    }

    private fun saveHighlights(parts: List<ReadableTextSelection>) {
        val paperDocument = document() ?: return
        val anchors = parts.map { it.toAnchor(paperDocument.documentSha256) ?: return invalidSelection() }
        if (anchors.size == 1) saveHighlight(anchors.single()) else saveSplitHighlights(anchors)
    }

    private fun invalidSelection() = toast(R.string.readable_reader_annotation_invalid_selection, Toast.LENGTH_LONG)

    private fun ReadableTextSelection.toAnchor(documentSha256: String): AnnotationSelection? = runCatching {
        AnnotationSelection(
            documentSha256 = documentSha256,
            blockId = blockId,
            startOffset = startOffset,
            endOffset = endOffset,
            quotePrefix = quotePrefix,
            quoteExact = quoteExact,
            quoteSuffix = quoteSuffix,
        )
    }.getOrNull()

    private fun saveSplitHighlights(anchors: List<AnnotationSelection>) {
        activity.lifecycleScope.launch {
            val results = withContext(Dispatchers.IO) {
                anchors.map { anchor ->
                    try {
                        logic().useCases.saveAnnotation.await(workId(), anchor, null)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    }
                }
            }
            val created = results.count { it is SaveAnnotationResult.Saved && it.created }
            val saved = results.count { it is SaveAnnotationResult.Saved }
            when {
                saved in 1 until results.size -> Snackbar.make(
                    webView,
                    activity.getString(R.string.readable_reader_annotation_saved_some, saved, results.size),
                    Snackbar.LENGTH_LONG,
                ).show()
                created > 0 -> Snackbar.make(
                    webView,
                    activity.resources.getQuantityString(R.plurals.readable_reader_annotation_saved_parts, created, created),
                    Snackbar.LENGTH_LONG,
                ).show()
                results.any { it == null } ->
                    toast(R.string.readable_reader_annotation_save_failed, Toast.LENGTH_LONG)
                results.any { it == SaveAnnotationResult.OverlapsExisting } ->
                    toast(R.string.readable_reader_annotation_overlap, Toast.LENGTH_LONG)
                results.any { it is SaveAnnotationResult.Saved } -> Unit
                else -> toast(R.string.readable_reader_annotation_stale_document, Toast.LENGTH_LONG)
            }
        }
    }

    private fun saveHighlight(anchor: AnnotationSelection) {
        activity.lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { logic().useCases.saveAnnotation.await(workId(), anchor, null) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                toast(R.string.readable_reader_annotation_save_failed, Toast.LENGTH_LONG)
                return@launch
            }
            when (result) {
                is SaveAnnotationResult.Saved -> if (result.created) {
                    Snackbar.make(webView, R.string.readable_reader_annotation_saved, Snackbar.LENGTH_LONG)
                        .setAction(R.string.readable_reader_annotation_add_note) { showEditEditor(result.annotation) }
                        .show()
                } else {
                    showEditEditor(result.annotation)
                }
                SaveAnnotationResult.OverlapsExisting ->
                    toast(R.string.readable_reader_annotation_overlap, Toast.LENGTH_LONG)
                SaveAnnotationResult.InvalidNote ->
                    toast(R.string.readable_reader_annotation_save_failed, Toast.LENGTH_LONG)
                SaveAnnotationResult.PaperNotFound,
                SaveAnnotationResult.DocumentNotCurrent,
                -> toast(R.string.readable_reader_annotation_stale_document, Toast.LENGTH_LONG)
            }
        }
    }

    private fun showEditEditor(annotation: Annotation) {
        val editor = createEditor(
            title = activity.getString(R.string.readable_reader_annotation_editor_title),
            quote = annotation.quoteExact,
            note = annotation.note,
            saveLabel = activity.getString(R.string.readable_reader_annotation_save_note),
        )
        editor.save.setOnClickListener {
            setEditorBusy(editor, true)
            activity.lifecycleScope.launch {
                val result = try {
                    withContext(Dispatchers.IO) {
                        logic().useCases.updateAnnotationNote.await(annotation.id, editor.note.text?.toString())
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    toast(R.string.readable_reader_annotation_save_failed, Toast.LENGTH_LONG)
                    setEditorBusy(editor, false)
                    return@launch
                }
                when (result) {
                    is UpdateAnnotationNoteResult.Updated -> {
                        toast(R.string.readable_reader_annotation_note_saved, Toast.LENGTH_SHORT)
                        editor.dialog.dismiss()
                    }
                    UpdateAnnotationNoteResult.InvalidNote -> showInvalidNote(editor)
                    UpdateAnnotationNoteResult.NotFound -> {
                        toast(R.string.readable_reader_annotation_missing, Toast.LENGTH_LONG)
                        editor.dialog.dismiss()
                    }
                }
            }
        }
        editor.delete.setOnClickListener { confirmDelete(annotation) { editor.dialog.dismiss() } }
        editor.dialog.showExpanded()
    }

    private fun createEditor(
        title: String,
        quote: String,
        note: String?,
        saveLabel: String,
    ): AnnotationEditor {
        val content = activity.layoutInflater.inflate(R.layout.sheet_readable_annotation, null)
        content.findViewById<TextView>(R.id.readable_annotation_title).text = title
        content.findViewById<TextView>(R.id.readable_annotation_quote).text = quote
        val noteInput = content.findViewById<TextInputEditText>(R.id.readable_annotation_note).apply {
            filters = arrayOf(InputFilter.LengthFilter(MAX_ANNOTATION_NOTE_LENGTH))
            setText(note.orEmpty())
            setSelection(text?.length ?: 0)
        }
        val dialog = BottomSheetDialog(activity).apply { setContentView(content) }
        val close = content.findViewById<MaterialButton>(R.id.readable_annotation_close).apply {
            setOnClickListener { dialog.dismiss() }
        }
        return AnnotationEditor(
            dialog = dialog,
            noteContainer = content.findViewById(R.id.readable_annotation_note_container),
            note = noteInput,
            save = content.findViewById<MaterialButton>(R.id.readable_annotation_save).apply { text = saveLabel },
            delete = content.findViewById(R.id.readable_annotation_delete),
            close = close,
        )
    }

    private fun confirmDelete(annotation: Annotation, onDeleted: () -> Unit) {
        MaterialAlertDialogBuilder(activity)
            .setTitle(R.string.readable_reader_annotation_delete_title)
            .setMessage(R.string.readable_reader_annotation_delete_body)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ ->
                activity.lifecycleScope.launch {
                    val result = try {
                        withContext(Dispatchers.IO) { logic().useCases.removeAnnotation.await(annotation.id) }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        toast(R.string.readable_reader_annotation_delete_failed, Toast.LENGTH_LONG)
                        return@launch
                    }
                    if (result is RemoveAnnotationResult.Removed) {
                        showDeletedAnnotationSnackbar(result.annotation)
                    } else {
                        toast(R.string.readable_reader_annotation_missing, Toast.LENGTH_SHORT)
                    }
                    onDeleted()
                }
            }
            .show()
    }

    private fun showDeletedAnnotationSnackbar(annotation: Annotation) {
        Snackbar.make(webView, R.string.readable_reader_annotation_deleted, ANNOTATION_UNDO_WINDOW_MILLIS)
            .setAction(R.string.readable_reader_annotation_undo) { restoreDeletedAnnotation(annotation) }
            .show()
    }

    private fun restoreDeletedAnnotation(annotation: Annotation) {
        activity.lifecycleScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { logic().useCases.restoreAnnotation.await(annotation) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                toast(R.string.readable_reader_annotation_save_failed, Toast.LENGTH_LONG)
                return@launch
            }
            when (result) {
                RestoreAnnotationResult.Restored,
                RestoreAnnotationResult.AlreadyExists,
                -> Unit
                RestoreAnnotationResult.OverlapsExisting ->
                    toast(R.string.readable_reader_annotation_overlap, Toast.LENGTH_LONG)
                RestoreAnnotationResult.PaperNotFound ->
                    toast(R.string.readable_reader_annotation_missing, Toast.LENGTH_LONG)
            }
        }
    }

    private fun showInvalidNote(editor: AnnotationEditor) {
        editor.noteContainer.error = activity.getString(R.string.readable_reader_annotation_note_too_long)
        setEditorBusy(editor, false)
    }

    private fun setEditorBusy(editor: AnnotationEditor, busy: Boolean) {
        editor.note.isEnabled = !busy
        editor.save.isEnabled = !busy
        editor.delete.isEnabled = !busy
        editor.close.isEnabled = !busy
    }

    private fun BottomSheetDialog.showExpanded() {
        setOnShowListener {
            findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.let { sheet ->
                BottomSheetBehavior.from(sheet).state = BottomSheetBehavior.STATE_EXPANDED
            }
        }
        show()
    }

    private fun toast(message: Int, duration: Int) {
        Toast.makeText(activity, message, duration).show()
    }
}

private data class AnnotationEditor(
    val dialog: BottomSheetDialog,
    val noteContainer: TextInputLayout,
    val note: TextInputEditText,
    val save: MaterialButton,
    val delete: MaterialButton,
    val close: MaterialButton,
)

private const val PREVIEW_LENGTH = 72
private const val ANNOTATION_UNDO_WINDOW_MILLIS = 5_000
private val PREVIEW_WHITESPACE = Regex("\\s+").toPattern()
private val READABLE_ANNOTATION_ID = Regex("ann-[0-9a-f]{64}")

internal fun readableAnnotationJumpId(raw: String?): String? = raw?.takeIf(READABLE_ANNOTATION_ID::matches)

internal fun readableAnnotationLabel(quoteExact: String, note: String?): String {
    val quote = quoteExact.annotationPreview()
    val notePreview = note?.annotationPreview().orEmpty()
    return if (notePreview.isBlank()) quote else "$quote\n$notePreview"
}

private fun String.annotationPreview(): String {
    val whitespace = PREVIEW_WHITESPACE.matcher(this)
    if (!whitespace.find()) return trim().take(PREVIEW_LENGTH)

    val preview = StringBuilder(PREVIEW_LENGTH)
    var start = 0
    do {
        preview.append(this, start, whitespace.start())
        if (preview.length >= PREVIEW_LENGTH && !preview.first().isWhitespace() && !preview.last().isWhitespace()) {
            return preview.substring(0, PREVIEW_LENGTH)
        }
        if (preview.isNotEmpty()) preview.append(' ')
        start = whitespace.end()
    } while (whitespace.find())
    return preview.append(this, start, length).toString().trim().take(PREVIEW_LENGTH)
}
