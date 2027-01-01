package dev.paperreader.app.reader

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import com.google.android.material.button.MaterialButton
import dev.paperreader.app.R
import java.lang.ref.WeakReference
import java.math.BigDecimal
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener

internal data class ReadAloudBlock(val id: String, val text: String, val nextOffset: Int)

internal class ReadableReadAloud(
    private val activity: AppCompatActivity,
    private val webView: ReadablePaperWebView,
    private val bar: View,
    private val menuItem: () -> MenuItem?,
) : DefaultLifecycleObserver {
    private enum class State { IDLE, SPEAKING, PAUSED }

    private data class Utterance(val id: String, val blockId: String, val text: String)

    private val handler = Handler(Looper.getMainLooper())
    private val pending = ArrayDeque<Utterance>()
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var state = State.IDLE
    private var lastBlock: ReadAloudBlock? = null
    private var currentBlockId: String? = null
    private var sequence = 0L
    private var requestSerial = 0
    private var awaitingRequest = 0
    private var speechRate = ReadablePaperLayoutPreferences(activity).speechRate()

    private var engineCallbacks: WeakEngineCallbacks? = null

    private var generation = 0

    val isActive: Boolean
        get() = state != State.IDLE

    init {
        activity.lifecycle.addObserver(this)
        bar.findViewById<MaterialButton>(R.id.readable_read_aloud_toggle).setOnClickListener { togglePlayback() }
        bar.findViewById<MaterialButton>(R.id.readable_read_aloud_stop).setOnClickListener { stop() }
        bar.findViewById<MaterialButton>(R.id.readable_read_aloud_speed).apply {
            setOnClickListener { changeSpeechRate(nextSpeechRate(speechRate)) }
            setOnLongClickListener {
                openVoiceSettings()
                true
            }
        }
    }

    fun toggleListening() {
        if (isActive) stop() else start()
    }

    fun start() {
        if (state != State.IDLE) return
        generation += 1
        state = State.SPEAKING
        render()
        val engine = tts
        if (engine == null) {
            val callbacks = WeakEngineCallbacks(this)
            val created = TextToSpeech(activity.applicationContext, callbacks)
            created.setOnUtteranceProgressListener(callbacks)
            engineCallbacks = callbacks
            tts = created
        } else if (ttsReady) {
            continueSpeaking()
        }
    }

    fun stop() {
        generation += 1
        if (state == State.IDLE) return
        state = State.IDLE
        awaitingRequest = 0
        pending.clear()
        lastBlock = null
        if (currentBlockId != null) webView.clearReadAloudMark()
        currentBlockId = null
        tts?.stop()
        render()
    }

    fun stopForJump(): () -> Unit {
        val previous = state
        stop()
        val jump = generation
        return {
            val current = jump == generation && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
            if (previous != State.IDLE && current) {
                start()
                if (previous == State.PAUSED) pause()
            }
        }
    }

    fun release() {
        stop()
        handler.removeCallbacksAndMessages(null)
        releaseEngine()
    }

    override fun onStop(owner: LifecycleOwner) {
        stop()
    }

    override fun onDestroy(owner: LifecycleOwner) {
        release()
    }

    private fun togglePlayback() {
        when (state) {
            State.SPEAKING -> pause()
            State.PAUSED -> resume()
            State.IDLE -> Unit
        }
    }

    private fun pause() {
        state = State.PAUSED
        tts?.stop()
        render()
    }

    private fun resume() {
        state = State.SPEAKING
        render()
        if (ttsReady) continueSpeaking()
    }

    private fun engineInitialized(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) return fail()
        val languageReady = listOf(Locale.getDefault(), Locale.US)
            .any { engine.setLanguage(it) >= TextToSpeech.LANG_AVAILABLE }
        if (!languageReady) return fail()
        ttsReady = true
        engine.setSpeechRate(speechRate)
        if (state == State.SPEAKING) continueSpeaking()
    }

    private fun continueSpeaking() {
        if (pending.isEmpty()) requestBatch(0) else speakPending()
    }

    private fun requestBatch(attempt: Int) {
        requestSerial += 1
        val request = requestSerial
        awaitingRequest = request
        webView.readAloudBlocks(lastBlock, activity.getString(R.string.readable_read_aloud_equation)) { raw ->
            if (awaitingRequest != request) return@readAloudBlocks
            val blocks = readAloudBlocksFromScriptResult(raw) ?: return@readAloudBlocks
            awaitingRequest = 0
            if (blocks.isEmpty()) stop() else enqueue(blocks)
        }
        handler.postDelayed({ retryBatch(request, attempt) }, BATCH_WATCHDOG_MILLIS)
    }

    private fun retryBatch(request: Int, attempt: Int) {
        if (awaitingRequest != request) return
        if (attempt < MAX_BATCH_ATTEMPTS) requestBatch(attempt + 1) else fail()
    }

    private fun enqueue(blocks: List<ReadAloudBlock>) {
        val limit = TextToSpeech.getMaxSpeechInputLength()
        val added = mutableListOf<Utterance>()
        for (block in blocks) {
            for (chunk in splitForSpeech(block.text, limit)) {
                sequence += 1
                added += Utterance("rab-$sequence", block.id, chunk)
            }
            lastBlock = block
        }
        pending.addAll(added)
        val engine = tts ?: return
        if (state == State.SPEAKING && ttsReady) {
            added.forEach { speak(engine, it, TextToSpeech.QUEUE_ADD) }
        }
    }

    private fun speakPending() {
        val engine = tts ?: return
        pending.forEachIndexed { index, utterance ->
            speak(engine, utterance, if (index == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD)
        }
    }

    private fun speak(engine: TextToSpeech, utterance: Utterance, mode: Int) {
        engine.speak(utterance.text, mode, null, utterance.id)
    }

    private fun utteranceStarted(id: String?) {
        if (state != State.SPEAKING) return
        val utterance = pending.firstOrNull { it.id == id } ?: return
        if (utterance.blockId == currentBlockId) return
        currentBlockId = utterance.blockId
        webView.scrollToReadAloudBlock(utterance.blockId)
    }

    private fun utteranceFinished(id: String?) {
        val utterance = pending.firstOrNull { it.id == id } ?: return
        pending.remove(utterance)
        if (state == State.SPEAKING && pending.isEmpty()) requestBatch(0)
    }

    private fun changeSpeechRate(rate: Float) {
        speechRate = rate
        ReadablePaperLayoutPreferences(activity).saveSpeechRate(rate)
        if (ttsReady) tts?.setSpeechRate(rate)
        if (state == State.SPEAKING && ttsReady) speakPending()
        render()
    }

    private fun openVoiceSettings() {
        try {
            activity.startActivity(Intent(TTS_SETTINGS_ACTION))
        } catch (error: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.readable_read_aloud_voice_unavailable, Toast.LENGTH_LONG).show()
        }
    }

    private fun fail() {
        stop()
        releaseEngine()
        Toast.makeText(activity, R.string.readable_read_aloud_unavailable, Toast.LENGTH_LONG).show()
    }

    private fun releaseEngine() {
        engineCallbacks?.detach()
        engineCallbacks = null
        tts?.setOnUtteranceProgressListener(null)
        tts?.shutdown()
        tts = null
        ttsReady = false
    }

    private fun render() {
        bar.visibility = if (isActive) View.VISIBLE else View.GONE
        bar.findViewById<MaterialButton>(R.id.readable_read_aloud_toggle).setText(
            if (state == State.PAUSED) R.string.readable_read_aloud_resume else R.string.readable_read_aloud_pause,
        )
        val speed = speechRateLabel(speechRate)
        bar.findViewById<MaterialButton>(R.id.readable_read_aloud_speed).apply {
            text = activity.getString(R.string.readable_read_aloud_speed, speed)
            contentDescription = activity.getString(R.string.readable_read_aloud_speed_description, speed)
        }
        menuItem()?.setTitle(
            if (isActive) R.string.readable_reader_stop_listening else R.string.readable_reader_listen,
        )
    }

    private companion object {
        const val BATCH_WATCHDOG_MILLIS = 2_000L
        const val MAX_BATCH_ATTEMPTS = 3
    }

    private class WeakEngineCallbacks(owner: ReadableReadAloud) : UtteranceProgressListener(), TextToSpeech.OnInitListener {
        private val owner = WeakReference(owner)

        fun detach() = owner.clear()

        private fun post(event: ReadableReadAloud.() -> Unit) {
            val target = owner.get() ?: return
            target.handler.post { target.event() }
        }

        override fun onInit(status: Int) {
            post { engineInitialized(status) }
        }

        override fun onStart(utteranceId: String?) {
            post { utteranceStarted(utteranceId) }
        }

        override fun onDone(utteranceId: String?) {
            post { utteranceFinished(utteranceId) }
        }

        @Deprecated("Replaced by onError(String, Int)")
        override fun onError(utteranceId: String?) {
            post { utteranceFinished(utteranceId) }
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            post { utteranceFinished(utteranceId) }
        }
    }
}

private const val READ_ALOUD_INLINE_MATH_CHARS = 24
private const val TTS_SETTINGS_ACTION = "com.android.settings.TTS_SETTINGS"
internal const val DEFAULT_SPEECH_RATE = 1f
internal val SPEECH_RATES = listOf(0.75f, 1f, 1.25f, 1.5f, 2f)

internal fun validSpeechRate(stored: Float): Float = if (stored in SPEECH_RATES) stored else DEFAULT_SPEECH_RATE

internal fun nextSpeechRate(current: Float): Float {
    val index = SPEECH_RATES.indexOf(validSpeechRate(current))
    return SPEECH_RATES[(index + 1) % SPEECH_RATES.size]
}

internal fun speechRateLabel(rate: Float): String =
    BigDecimal(rate.toString()).stripTrailingZeros().toPlainString()

internal const val READ_ALOUD_MARK = "data-paperreader-speaking"

internal fun readableReadAloudBatchScript(previous: ReadAloudBlock?, equationLabel: String): String {
    val afterId = previous?.id
    require(afterId == null || afterId.matches(SAFE_READER_ELEMENT_ID))
    val after = afterId?.let { "'$it'" } ?: "null"
    val equation = JSONObject.quote(equationLabel)
    return """
        (() => {
          const afterId = $after;
          const root = document.querySelector('.paperreader-document') || document.body;
          const tags = ['P', 'LI', 'FIGCAPTION', 'H1', 'H2', 'H3', 'H4', 'H5', 'H6'];
          const skip = 'nav, table, pre, code, [role="navigation"], .ltx_bibliography, .ltx_title_bibliography, .ltx_note, .ltx_role_footnote, .ltx_role_footnotetext, .ltx_TOC, .ltx_note_frontmatter';
          const blockSelector = '[data-paperreader-block-id]';
          const blocks = [];
          let seekingId = afterId !== null;
          let seekingTop = !seekingId;
          for (const element of root.querySelectorAll(blockSelector)) {
            const id = element.getAttribute('data-paperreader-block-id');
            if (seekingId && id !== afterId) continue;
            if (!tags.includes(element.tagName) || element.closest(skip) || element.querySelector(blockSelector)) continue;
            let offset = 0;
            if (seekingId) {
              seekingId = false;
              offset = ${previous?.nextOffset ?: 0};
              if (!offset) continue;
            }
            if (seekingTop && element.getBoundingClientRect().top < 0) continue;
            seekingTop = false;
            let source = element;
            if (element.querySelector('math, annotation, annotation-xml')) {
              source = element.cloneNode(true);
              source.querySelectorAll('annotation, annotation-xml').forEach(node => node.remove());
              source.querySelectorAll('math').forEach(math => {
                const symbols = (math.textContent || '').replace(/\s+/g, ' ').trim();
                const inline = math.getAttribute('display') !== 'block';
                const spoken = inline && symbols && symbols.length <= $READ_ALOUD_INLINE_MATH_CHARS ? symbols : $equation;
                math.replaceWith(document.createTextNode(' ' + spoken + ' '));
              });
            }
            const text = (source.textContent || '').replace(/\s+/g, ' ').trim();
            while (offset < text.length && blocks.length < $READ_ALOUD_BATCH_BLOCKS) {
              let end = offset + $READ_ALOUD_BLOCK_CHARS;
              if (end < text.length) {
                const space = text.slice(offset, end + 1).lastIndexOf(' ');
                if (space > 0) end = offset + space;
                else if (/[\uD800-\uDBFF]/.test(text[end - 1])) end--;
              }
              const piece = text.slice(offset, end);
              offset = text[end] === ' ' ? end + 1 : end;
              blocks.push({ id, text: piece, nextOffset: offset < text.length ? offset : 0 });
            }
            if (blocks.length === $READ_ALOUD_BATCH_BLOCKS) break;
          }
          return JSON.stringify(blocks);
        })()
    """.trimIndent()
}

internal fun readableReadAloudScrollScript(blockId: String): String {
    require(blockId.matches(SAFE_READER_ELEMENT_ID))
    return """
        (() => {
          const target = document.querySelector('[data-paperreader-block-id="$blockId"]');
          if (target) {
            const margin = 72;
            const rect = target.getBoundingClientRect();
            if (rect.top < margin || rect.bottom > window.innerHeight - margin) {
              target.scrollIntoView({ block: 'center', behavior: 'auto' });
            }
          }
          document.querySelectorAll('[$READ_ALOUD_MARK]').forEach(node => node.removeAttribute('$READ_ALOUD_MARK'));
          if (!target) return false;
          target.setAttribute('$READ_ALOUD_MARK', '');
          return true;
        })()
    """.trimIndent()
}

internal fun readableReadAloudClearScript(): String = """
    (() => {
      document.querySelectorAll('[$READ_ALOUD_MARK]').forEach(node => node.removeAttribute('$READ_ALOUD_MARK'));
      return true;
    })()
""".trimIndent()

internal fun readAloudBlocksFromScriptResult(result: String?): List<ReadAloudBlock>? {
    if (result.isNullOrBlank() || result == "null") return null
    val encoded = runCatching { JSONTokener(result).nextValue() as? String }.getOrNull() ?: return null
    val array = runCatching { JSONArray(encoded) }.getOrNull() ?: return null
    return (0 until minOf(array.length(), READ_ALOUD_BATCH_BLOCKS)).mapNotNull { index ->
        val item = array.optJSONObject(index) ?: return@mapNotNull null
        val id = item.optString("id")
        val text = item.optString("text").trim().take(READ_ALOUD_BLOCK_CHARS)
        if (!id.matches(SAFE_READER_ELEMENT_ID) || text.isEmpty()) return@mapNotNull null
        ReadAloudBlock(id, text, item.optInt("nextOffset"))
    }
}

internal fun splitForSpeech(text: String, maxLength: Int): List<String> {
    require(maxLength > 0)
    val chunks = mutableListOf<String>()
    val current = StringBuilder()
    fun flush() {
        val piece = current.toString().trim()
        if (piece.isNotEmpty()) chunks += piece
        current.clear()
    }
    for (sentence in text.trim().split(READ_ALOUD_SENTENCE_BOUNDARY)) {
        var rest = sentence.trim()
        while (rest.length > maxLength) {
            val cut = rest.lastIndexOf(' ', startIndex = maxLength).takeIf { it > 0 } ?: maxLength
            flush()
            chunks += rest.substring(0, cut).trim()
            rest = rest.substring(cut).trim()
        }
        if (rest.isEmpty()) continue
        if (current.isNotEmpty() && current.length + 1 + rest.length > maxLength) flush()
        if (current.isNotEmpty()) current.append(' ')
        current.append(rest)
    }
    flush()
    return chunks
}

private val READ_ALOUD_SENTENCE_BOUNDARY = Regex("(?<=[.!?])\\s+")
private const val READ_ALOUD_BATCH_BLOCKS = 400
private const val READ_ALOUD_BLOCK_CHARS = 4000
