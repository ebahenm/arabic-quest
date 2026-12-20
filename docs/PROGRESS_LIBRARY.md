<!-- Track the library phases and handoff between feature branches. -->
# بيت الحكمة · The House of Wisdom

Work one phase per branch. Wait for green CI and explicit instructions before the next phase. Leave PRs unmerged.

- [x] L1 · `feature/library-l1` — backend implementation ready for review. Check the PR for the latest CI result.
- [x] L2a · `feature/library-l2a` — reader, Arabic typography, pagination, progress, bookmarks, TOC and search.
- [x] L2b · `feature/library-l2b` — page turns, spreads, highlights, notes and detached anchors.
- [x] L3 · `feature/library-l3` — bookshelf, generated covers, filters and continue reading.
- [x] L4 · `feature/library-l4` — admin editor, uploads, publication controls and aggregate counts.
- [x] L5 · `feature/library-l5` — offline sync, accessibility and operator guide.

Keep public mode off by default. Do not bundle any edition until its exact source and reuse rights have been checked.

## L1 handoff

Local verification passed all 154 tests in one `mvn clean test` run, including nine library tests. H2, synthetic text and mocked S3 writes were used. Live Neon and S3 verification remain outstanding.

- [x] Install the five tables through `LibrarySchema` during startup. One reading position per user, day and book feeds the existing journey. The newest position is the resume point.
- [x] Use `LibraryCatalogService` for drafts and publication. A private draft stays with its owner. Public mode defaults to false and never overrides the private lock.
- [x] Use `LibraryImportService.prepare` for UTF-8 HTML, Markdown or EPUB. The input limit is 16 MiB and the expanded EPUB limit is 32 MiB. The target is 1,800 words per chunk.
- [x] Store a chapter array in `manifest.json`, token postings in `index.json` and numbered chunks in `1.html`, `2.html` and so on under `library-books/<uuid>/`. Bundled files belong under `src/main/resources/`, outside static assets.
- [x] Private S3 storage uses `LIBRARY_S3_ENDPOINT` (HTTPS), `LIBRARY_S3_BUCKET`, `LIBRARY_S3_KEY`, `LIBRARY_S3_SECRET` and optional `LIBRARY_S3_REGION` (default `us-east-1`). L4 should check `uploadsEnabled()` before exposing upload actions.
- [x] L2a reader routes wrap `LibraryReadingService`, deriving users from the session. Anonymous published reads require `LIBRARY_PUBLIC_MODE=true`. Reading writes require authentication.

## L2a handoff

- [x] Stacked on [L1 #48](https://github.com/ebahenm/arabic-quest/pull/48). Use `/library/reader.html?book=<uuid>` with a published book or the owner's private edition. No editions ship with this phase.
- [x] Page numbers are chapter-local. Resume and bookmarks store chunk ID and relative page fraction, so reflow can move the exact line. The new `library_chapter_progress` table records each chapter's furthest position independently.
- [x] The reader requests only the selected chapter. Search reads the separate token index. Appearance settings stay on the device. Signed-in positions and bookmarks sync through the server.
- [x] Arabic WOFF2 subsets from [Google Fonts](https://fonts.googleapis.com/css2?family=Amiri&family=Scheherazade+New&display=swap) ship with the [Amiri](https://github.com/google/fonts/tree/main/ofl/amiri) and [Scheherazade New](https://github.com/google/fonts/tree/main/ofl/scheherazadenew) OFL licenses.
- [x] Verified with MockMvc session cookies, H2 and mocked S3. Headless Chrome with a synthetic two-chapter book and mock API covered 360×800, 390×844, 430×932, 844×390 and 1280×800, including reflow, search, bookmarks and reload.

## L2b handoff

- [x] Stacked on [L2a #49](https://github.com/ebahenm/arabic-quest/pull/49). At 1024×560 and larger, turns advance two RTL pages. Narrower or shorter screens keep one page. Sound and curl start off. Reduced motion disables animation.
- [x] Select text within one chunk to add a private note. Tap the highlight to edit, or open the pencil drawer. Quote, prefix, suffix and chunk ID are stored in the existing highlight table. No offsets or schema changes.
- [x] Only loaded chapters are matched. Opening a note from another chapter loads it first. Missing or ambiguous quotes remain editable in the drawer as detached notes. No background full-book scan.
- [x] Run `node --test src/test/js/library-anchors.test.mjs` for repeated quotes, tashkeel, edits and ambiguity. Headless Chrome with a synthetic book covered overlapping selections, removal of the source passage, odd spreads, reduced motion and opt-in audio.

## L3 handoff

- [x] Stacked on [L2b #50](https://github.com/ebahenm/arabic-quest/pull/50). Open `/library/index.html` from the student journey or return from the reader using the library emblem.
- [x] `GET /api/library/books` lists readable published editions and the current owner's private editions. Unpublished editorial drafts stay hidden. No book bodies or annotations are loaded. Progress is weighted by chapter word count. Resume opens the most recently read unfinished book.
- [x] Signed-in readers see streak and badge information from the existing journey API. No new cash, streak or schema logic. Public mode remains off by default.
- [x] Chrome with synthetic metadata at widths 360, 390, 430, 880 and 1280 verified covers, spines, Arabic search, filters, sorting and resume links. No external images. No demonstration books were added to the catalog.

## L4 handoff

- [x] Based on `main` at `7774625` after #48–51 merged. Expand House of Wisdom on Admin Home. The editor reuses the shelf cover generator and the authenticated admin API helper.
- [x] Configure the four S3 settings listed in L1 for uploads. Without them the editor explains why file selection is disabled. The application multipart limits are 16 MiB per file and 17 MiB per request.
- [x] Preview EPUB, HTML or Markdown to see removed tags, chapter and chunk counts and a plain-text sample. Saving a new draft processes the file again. No preview body is saved to PostgreSQL.
- [x] Only owners can edit drafts. Personal editions stay locked. Publishing requires the saved license type, source URL and edition note plus an explicit verification of that edition. Published editions are read-only.
- [x] Counts include distinct readers active over the last 30 calendar days. The chapter ranking includes only published books and aggregate highlight counts. No private notes or quotes appear.

## L5 handoff

- [x] Stacked on [L4 #52](https://github.com/ebahenm/arabic-quest/pull/52). The root service worker serves the library shell and fonts offline. Reader settings show chunk count, storage and a full-book download toggle.
- [x] Chrome with a synthetic book and mock API verified network loss, offline reload and chapter navigation, queued progress and annotation changes, reconnect, removal and logout isolation.
- [x] Audited keyboard landmarks, bilingual labels, focus indicators, reduced motion and all four reader palettes. Darkened parchment controls. Run the two Node tests listed in the [operator guide](HOUSE_OF_WISDOM_LIBRARY.md).
- [ ] Before deployment, verify live storage and offline behavior with a licensed edition on target devices. Screen-reader testing with VoiceOver and TalkBack remains outstanding.
