# Original PDF

Search, zoom, page position, validated page jump, exact-file progress, reading sessions, and page bookmarks.

The PDF opens at once from the stored file. Opening checks only that the file exists with its recorded size, and the
full SHA-256 check runs in the background. The saved page for this exact file is restored as soon as the document loads.
Until the check passes, reading progress, reading sessions, and bookmarks are not saved. A file that fails the check
closes the reader with the invalid-request message, and nothing is saved for it. Within one app process, a PDF whose SHA-256 passed is not
hashed again while its size, last-modified time, and file identity stay unchanged. The first check in each process
always hashes the file.

Contents lists the PDF's own outline, the bookmark tree in the file's `/Outlines` dictionary, with
nested entries indented under their parents. Entries resolve through direct page destinations, named
destinations, and GoTo actions. The app reads the file itself on a background thread, so the outline
works on every supported Android version. Entries whose destination does not resolve to a page are
listed but disabled. A PDF without an outline says so, and an outline that cannot be read says that
the PDF is unchanged. The app never builds an outline from headings.

On windows at least 840 dp wide, the reader menu's Page layout chooses Single page or Two pages. Two
pages show neighboring pages side by side, paired from page 1 as 1 and 2, then 3 and 4. The current
page is the left page of the spread for progress, the page indicator, bookmarks, and page jumps.
Search and page navigation use the viewer's own layout. The choice persists across launches. Page 1
is not shown alone as a cover.
