package dev.paperreader.app.reader

import dev.paperreader.logic.domain.Annotation

internal data class ReadableTextSelection(
    val blockId: String,
    val startOffset: Int,
    val endOffset: Int,
    val quotePrefix: String,
    val quoteExact: String,
    val quoteSuffix: String,
)

internal const val READABLE_SELECTION_MAX_BLOCKS = 12

internal enum class ReadableSelectionFailure {
    EMPTY,
    TOO_LONG,
    INVALID,
}

internal sealed interface ReadableSelectionResult {
    data class Ready(val parts: List<ReadableTextSelection>, val quote: String) : ReadableSelectionResult
    data class Unavailable(val reason: ReadableSelectionFailure) : ReadableSelectionResult
}

internal fun readableSectionNavigationScript(anchor: String): String {
    require(anchor.matches(SAFE_READER_ELEMENT_ID))
    return """
        (() => {
          const target = document.getElementById('$anchor');
          if (!target) return false;
          target.scrollIntoView({ block: 'start', behavior: 'auto' });
          return true;
        })()
    """.trimIndent()
}

internal fun readableSectionStepScript(anchors: List<String>, forward: Boolean): String {
    anchors.forEach { require(it.matches(SAFE_READER_ELEMENT_ID)) }
    val ids = anchors.joinToString(",") { "'$it'" }
    val step = if (forward) 1 else -1
    return """
        (() => {
          const anchors = [$ids];
          let current = -1;
          anchors.forEach((id, index) => {
            const element = document.getElementById(id);
            if (!element) return;
            const margin = parseFloat(getComputedStyle(element).scrollMarginTop) || 0;
            if (element.getBoundingClientRect().top <= margin + 8) current = index;
          });
          for (let index = current + ($step); index >= 0 && index < anchors.length; index += ($step)) {
            const target = document.getElementById(anchors[index]);
            if (target) {
              target.scrollIntoView({ block: 'start', behavior: 'auto' });
              return true;
            }
          }
          return false;
        })()
    """.trimIndent()
}

internal fun readableSelectionCaptureScript(forSharing: Boolean = false): String = """
    (() => {
      const selection = window.getSelection();
      if (!selection || selection.rangeCount !== 1 || selection.isCollapsed) return { status: 'empty' };
      const range = selection.getRangeAt(0);
      const exactAll = range.toString();
      if (!exactAll.trim()) return { status: 'empty' };
      if (!$forSharing && exactAll.length > 2000) return { status: 'too_long' };
      const blocks = Array.from(document.querySelectorAll('[data-paperreader-block-id]'))
        .filter(block => range.intersectsNode(block) && !block.querySelector('[data-paperreader-block-id]'));
      if (!blocks.length || blocks.length > $READABLE_SELECTION_MAX_BLOCKS) return { status: blocks.length ? 'too_long' : 'invalid' };
      const parts = [];
      for (const block of blocks) {
        const part = document.createRange();
        part.selectNodeContents(block);
        if (block.contains(range.startContainer)) part.setStart(range.startContainer, range.startOffset);
        if (block.contains(range.endContainer)) part.setEnd(range.endContainer, range.endOffset);
        const exact = part.toString();
        if (!exact.trim()) continue;
        const before = document.createRange();
        before.selectNodeContents(block);
        before.setEnd(part.startContainer, part.startOffset);
        const start = before.toString().length;
        const end = start + exact.length;
        const full = block.textContent || '';
        if (start < 0 || end > full.length || full.slice(start, end) !== exact) return { status: 'invalid' };
        parts.push({
          blockId: block.getAttribute('data-paperreader-block-id'),
          startOffset: start,
          endOffset: end,
          quotePrefix: full.slice(Math.max(0, start - 64), start),
          quoteExact: exact,
          quoteSuffix: full.slice(end, Math.min(full.length, end + 64))
        });
      }
      if (!parts.length) return { status: 'empty' };
      let quote = '';
      if ($forSharing) {
        const shared = range.cloneContents();
        shared.querySelectorAll('annotation, annotation-xml').forEach(node => node.remove());
        quote = shared.textContent.replace(/\s+/g, ' ').trim().slice(0, ${READABLE_QUOTE_SHARE_MAX_CHARS + 1});
        if (!quote) return { status: 'empty' };
      }
      return { status: 'ready', parts, quote };
    })()
""".trimIndent()

internal fun readableAnnotationRenderScript(annotations: List<Annotation>): String {
    val safe = annotations
        .asSequence()
        .filter { it.id.matches(SAFE_READER_ELEMENT_ID) && it.blockId.matches(SAFE_READER_ELEMENT_ID) }
        .filter { it.startOffset >= 0 && it.endOffset > it.startOffset }
        .sortedWith(compareBy<Annotation> { it.blockId }.thenByDescending { it.startOffset })
        .map { annotation ->
            "{id:'${annotation.id}',blockId:'${annotation.blockId}',start:${annotation.startOffset}," +
                "end:${annotation.endOffset},hasNote:${!annotation.note.isNullOrBlank()}}"
        }
        .joinToString(",")
    return """
        (() => {
          const parents = new Set();
          document.querySelectorAll('.paperreader-highlight').forEach(mark => {
            const parent = mark.parentNode;
            while (mark.firstChild) parent.insertBefore(mark.firstChild, mark);
            parent.removeChild(mark);
            parents.add(parent);
          });
          parents.forEach(parent => parent.normalize());
          const annotations = [$safe];
          if (!annotations.length) return 0;
          const needed = new Set(annotations.map(a => a.blockId));
          const blocks = new Map();
          if (needed.size <= 8) {
            needed.forEach(id => blocks.set(id, document.querySelector('[data-paperreader-block-id="' + id + '"]')));
          } else {
            for (const block of document.querySelectorAll('[data-paperreader-block-id]')) {
              const id = block.getAttribute('data-paperreader-block-id');
              if (needed.delete(id)) blocks.set(id, block);
              if (!needed.size) break;
            }
          }
          let applied = 0;
          let current = null;
          let nodes = [];
          let limit = 0;
          annotations.forEach(annotation => {
            const block = blocks.get(annotation.blockId);
            if (!block) return;
            if (block !== current || annotation.end > limit) {
              current = block;
              nodes = [];
              limit = 0;
              const walker = document.createTreeWalker(block, NodeFilter.SHOW_TEXT);
              while (walker.nextNode()) {
                const node = walker.currentNode;
                nodes.push({node, start: limit});
                limit += node.data.length;
              }
            }
            if (annotation.end > limit) return;
            limit = annotation.start;
            let wrapped = false;
            while (nodes.length) {
              const {node, start: nodeStart} = nodes[nodes.length - 1];
              if (nodeStart + node.data.length <= annotation.start) break;
              if (nodeStart >= annotation.start) nodes.pop();
              if (nodeStart >= annotation.end || !node.data.length) continue;
              const localStart = Math.max(0, annotation.start - nodeStart);
              const localEnd = Math.min(node.data.length, annotation.end - nodeStart);
              const selected = node.splitText(localStart);
              selected.splitText(localEnd - localStart);
              const insideLink = node.parentElement && node.parentElement.closest('a');
              const mark = document.createElement(insideLink ? 'mark' : 'a');
              mark.className = annotation.hasNote
                ? 'paperreader-highlight paperreader-highlight-note'
                : 'paperreader-highlight';
              mark.setAttribute('data-paperreader-annotation-id', annotation.id);
              if (mark.tagName === 'A') {
                mark.setAttribute('href', 'https://$LOCAL_RENDERER_HOST$READABLE_ANNOTATION_PATH_PREFIX' + annotation.id);
              }
              mark.setAttribute('title', annotation.hasNote
                ? 'Highlighted passage with note'
                : 'Highlighted passage');
              selected.parentNode.replaceChild(mark, selected);
              mark.appendChild(selected);
              wrapped = true;
            }
            if (wrapped) applied += 1;
          });
          return applied;
        })()
    """.trimIndent()
}

internal fun readableAnnotationNavigationScript(id: String): String {
    require(id.matches(SAFE_READER_ELEMENT_ID))
    return """
        (() => {
          const target = document.querySelector('[data-paperreader-annotation-id="$id"]');
          if (!target) return false;
          target.scrollIntoView({ block: 'center', behavior: 'auto' });
          return true;
        })()
    """.trimIndent()
}

internal fun List<Annotation>.hasSameRenderedAnchors(other: List<Annotation>): Boolean =
    size == other.size && indices.all { index ->
        val first = this[index]
        val second = other[index]
        first.id == second.id &&
            first.blockId == second.blockId &&
            first.startOffset == second.startOffset &&
            first.endOffset == second.endOffset &&
            first.note.isNullOrBlank() == second.note.isNullOrBlank()
    }

internal fun readableLayoutUpdateScript(layout: ReadablePaperLayout): String = """
    (() => {
      const root = document.documentElement;
      if (!root) return false;
      root.style.setProperty('--reader-line-height', '${layout.spacing.lineHeightCss}');
      root.style.setProperty('--reader-paragraph-margin', '${layout.spacing.paragraphMarginCss}');
      root.style.setProperty('--reader-side-margin', '${layout.sideMargin.cssPixels}px');
      return true;
    })()
""".trimIndent()
