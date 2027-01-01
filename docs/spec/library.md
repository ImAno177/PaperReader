# Library, updates, and backup

- Saving a search result is explicit. Opening a preview does not write to Room.
- Discover keeps the action to clear an active source filter outside the horizontally scrolling row.
- Collections are many-to-many. Deleting a collection never deletes papers.
- Tags are many-to-many labels, separate from collections. A tag name is normalized to Unicode NFC, then trimmed.
  It is 1 to 64 characters, has no control characters, and is unique ignoring case. A paper has at most 50 tags.
  Adding a name that matches an existing tag attaches it. Renaming a tag to another tag's name merges the two.
  Deleting a tag removes it from every paper and never deletes papers.
- Paper details show a Tags section. With no tags it is one row with Add tags; otherwise it lists the tags with
  Edit tags. Either button adds a tag by typing a name or choosing one, and removes a tag by tapping it again.
  More > Tags renames and deletes tags, and deleting asks for confirmation.
- Paper details show a Note section. With no note it is one row with Add note; otherwise it shows the note with Edit.
  The note is free text, trimmed, at most 20,000 characters, and empty means no note. Each paper has at most one note.
- Paper details show a Read later row with Add to Read later or Remove from Read later. A paper in the queue keeps its
  position, and new papers join the end. Removing a paper from the library also removes it from the queue.
- Library search matches titles, authors, subjects, identifiers, abstracts, publication years, tag names, paper notes, and the
  quotes and notes of highlights. A query with several words also matches a phrase across authors, subjects,
  identifiers, or highlight text. Matching ignores case, and the query is trimmed.
- The Paper details header shows the source and year, with the DOI under the authors. Other identifiers appear once,
  under Identifiers.
- Paper details can copy or share a plain-text citation with available authors, year, title, and primary identifier.
  Sharing attaches no files or notes.
- Saved searches persist the exact provider snapshot and isolate per-provider failures. Refresh reads search settings
  separately from stored results. A citation observation time change alone updates the snapshot without marking the
  result unread.
- Refresh asks each provider for newest results when it lists that sort. Otherwise it asks for the first sort the
  provider lists, in the order relevance, newest, oldest.
- Background refresh is opt-in, network-constrained, and sequential across searches. It notifies only about newly
  unread results. If every attempted provider request fails with a rate limit or temporary unavailability, WorkManager
  schedules one retry after at least 30 minutes. Updates stay enabled.
- Manual and automatic refreshes skip a provider until its latest saved retry deadline across searches. Skipped
  requests change no stored results and do not count as attempts.
- Downloads and extraction are persisted tasks. Cancellation wins commit races, and a late completion cannot overwrite it.
- An interrupted PDF download resumes only when the server returns the same strong ETag or Last-Modified validator and
  the full remaining byte range with a known total size. The request uses `Range` with `If-Range`. An inconsistent range
  or byte count starts a fresh request. A download without a validator never resumes.
- Partial files are removed on success, on user cancellation, and when the response is invalid, too large, or a
  non-retryable HTTP error. Starting any download also removes partial files older than seven days from every paper
  directory, including those of removed papers and failed downloads.
- A downloaded PDF is removed only when it is missing or its size or SHA-256 no longer matches. If the file cannot be
  read, for example because another process holds a lock, the file and its record stay. The app reports that the PDF
  could not be opened, not that it is missing. No new download starts until the file is checked. A worker that rechecks
  a completed download stops after three attempts if the file stays unreadable. The download stays complete.
- Metadata backup is bounded, versioned, and validated. Formats and limits are in [Library transfer](library-transfer.md).
- Local PDF import copies and validates content into app-private staging before confirmation. Staging survives process
  recreation.

## Read later

More > Library > Read later lists the queued papers in their queue order. Each row opens the paper in the reader using the same
routing as Library, and has Up, Down, and Remove actions. Up and Down swap a paper with its neighbor, and the first and last
papers have no action past the edge. Remove takes a paper off the queue and keeps it in the library. The screen shows a
message when the queue is empty.

## Removing papers

Remove from library, in Paper details or from the selection overflow, asks for confirmation with the number of papers. A
paper with a local PDF or an active download or extraction task stays in the library, and Paper details or the snackbar
says so. The other papers are hidden at once, and the snackbar reads "Removed N papers" with Undo for 5 seconds.

- Undo restores every hidden paper unchanged. Nothing is deleted until the removal commits.
- The removal commits when the 5 seconds end, when the snackbar is dismissed, or when a second removal starts. Commit
  runs the same checks again. A paper that is refused at commit reappears, and the library reports how many stayed.
- Nothing about a pending removal is stored. If the app closes before the commit, the papers stay in the library.
- Commit deletes the saved metadata, identifiers, authors, reading progress, reading history, highlights, bookmarks,
  download task records, tag links, and collection links. It then deletes the paper's readable-document copy. These
  deletions cannot be undone after the commit.
- History and Updates may list a hidden paper until its removal commits.

## Batch actions on selected papers

While papers are selected, the top bar keeps Add to collection and shows an overflow menu with three actions:

- Add tags adds one tag name to every selected paper. The name is normalized as a tag name is elsewhere, and each paper
  keeps the 50-tag limit. The result reports how many papers received the tag and how many were already at the limit.
- Set reading status sets Unread, Reading, or Finished on every selected paper.
- Remove from library starts the removal described above.

A batch action that a paper refuses leaves that paper unchanged and reports that some changes could not be saved.

## Stats

More > Stats shows the library totals and a This week section. The section has one bar for each of the last seven days,
ending today, with the minutes read that day in the device's local time zone, the week's total, and the reading streak.
The streak counts consecutive days with reading, ending today or, when today has none yet, yesterday. The streak line
appears only when the streak is at least one day, and it counts every recorded day, not only the seven shown.

- Each session counts once in History. Stats splits each active interval at local midnight using the time zone at
  pause. Paused time adds no minutes. History and daily totals are saved in one transaction.
- Removing a history entry does not change the minutes already recorded for past days.
- Daily minutes are not part of the metadata or full library backup. Restoring a backup neither creates nor changes them.

## Highlights

More > Highlights lists every saved highlight in the library, newest first by the time it was made. Each entry shows the paper title, the
quote, and the note when one exists. The screen only reads annotations, and it shows "No highlights yet" when none exist.
The search button filters the list by paper title, quote, or note, ignoring case.

Tapping an entry opens the paper in the mobile reader at the highlight, using the same return point as other jumps. A
highlight is bound to its exact document hash. When the reader opens a different version, or the highlight is no longer in
the document, the reader says so, does not move the annotation, and leaves the reading position where it was.
