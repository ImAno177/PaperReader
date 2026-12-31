# Navigation and screens

## Navigation

Root destinations are Library, Search, Updates, History, and More. More groups settings into branches:

- Library: Collections, Tags, Highlights, Read later, and Stats.
- Add papers: Import PDF, Download queue, Sources, and Marketplace.
- App: Settings and About.

Appearance, Updates and notifications, and Data and backup are rows in Settings only, and Download queue, Sources, and About are
rows in More only, so each row appears once. Search and Marketplace also link to Sources.
About links to the project page, which holds help and feedback.

Root titles are large, left aligned, and near the top safe area, with no decorative divider.

## More and Settings

More and Settings are plain text lists. Each group of rows sits in one card with dividers. A row has a
title, an optional supporting line, and a trailing chevron, and no leading icon.

- A supporting line appears only for state or a value, such as the selected theme, On or Off, or a count.
- Settings row descriptions are search terms, so "restore" finds Data and backup.

## Library and paper views

- Tapping a saved paper opens the mobile arXiv version if one exists, otherwise the downloaded PDF. A paper
  with neither opens Paper details. Each card has a Paper details button. A long press selects the card; while
  papers are selected, a tap toggles a card. The top bar adds the selection to a collection, and its overflow menu adds
  tags, sets reading status, or removes the papers. Removal is undoable for 5 seconds, as in [Library](library.md#removing-papers).
  History and Updates open saved papers the same way.
- Grid cards wrap full titles, omit authors, and show one compact state row. List cards show at most two
  authors and a remainder count, with the Paper details button beside the source line. Reading-status filters
  show counts.
- Cards badge only what differs from the default: Finished, Reading without progress, and the highlight count.
  Unread papers and Reading papers with progress carry no status badge; the progress bar shows progress.
- The library shows a visible count only while a search or filter hides papers, as "3 of 2000".
- The Downloaded filter shows papers with a stored local PDF.
- Tag chips filter to papers with any selected tag and show only tags attached to saved papers. Tag filters
  combine with status, collection, and search filters.
- With two or more papers in the whole library, a Continue reading card resumes the most recently read paper
  that is in progress and not finished. Searching or filtering hides it. If the paper is first in the list, the
  Continue reading card stays visible only when a normal tap would open a different version or reader.
  The card reopens the version, and the HTML or PDF, that holds the saved progress. If that PDF copy is gone, it opens
  the paper as a normal tap does.
- Recently read sorts by the last reading-state change. Never-opened papers come last, newest saved first.
- When no paper matches, one action clears the query, status, collection, and tag filters. Sort and layout stay.
- Back closes library search. Root tabs restore their state, including the submitted search and scroll position.
- List and grid keep the first visible paper when the layout changes. Clearing the last filter returns to the
  unfiltered list at its own scroll position.
- Paper Detail shows DOI and license labels as text, not status badges.
- A zero-percent reading state reserves no space for a progress bar.

## Entry points

- A `https://arxiv.org` link (`/abs/`, `/pdf/`, or `/html/`, also `www.arxiv.org`) or a `https://doi.org` link (also
  `dx.doi.org`) opens PaperReader through the same identifier routing as shared text. An exact arXiv ID and version or a
  DOI opens the search preview, and the app never fetches the link itself. A link that is not an exact identifier shows
  the invalid-input message.
- The launcher has a static Search shortcut that opens the Search root. A dynamic Continue reading shortcut resumes the
  paper that the Library's Continue reading card resumes. It appears only while such a paper exists, and it updates when
  reading state changes.
- A home-screen Continue reading widget shows that paper's title and reading progress. Tapping it resumes the paper the
  same way. With nothing in progress, it shows an empty state with Open PaperReader, which opens the app. The widget
  refreshes after reading state changes, coalesced into one background refresh.

## Download queue

The Download queue groups queued and running work, failed and cancelled work, and succeeded work. An
aggregate indicator shows active progress. Each task shows its own progress and state. Open, cancel, retry,
and remove depend on task state. Back is predictable.

Updates lists download tasks under saved searches only while tasks exist or the queue fails to load. An empty
queue adds no section to Updates; More > Download queue still opens it. With no saved searches and no queue
section, Updates shows only the empty state, without a Saved searches heading.

## Accessibility and UX acceptance

- Every interactive element has a 48 dp minimum target that extends beyond its visible border.
- Navigation stays usable at 130% system font scale without label collisions or unexpected wrapping. At very large
  scales, primary navigation keeps its five targets and shows concise icons with full accessibility labels.
- State is never shown by color alone.
- Loading, empty, offline, rate-limited, invalid, permission, cancelled, and unavailable states use explicit copy in each
  shipped language, with a relevant recovery action.
- Search is reachable from every root destination without a fragile bottom-item hitbox.
