<!-- Track the library phases and handoff between feature branches. -->
# بيت الحكمة · The House of Wisdom

Work one phase per branch. Wait for green CI and explicit instructions before the next phase. Leave PRs unmerged.

- [x] L1 · `feature/library-l1` — backend implementation ready for review. Check the PR for the latest CI result.
- [ ] L2a · `feature/library-l2a` — reader, Arabic typography, pagination, progress, bookmarks, TOC and search.
- [ ] L2b · `feature/library-l2b` — page turns, spreads, highlights, notes and detached anchors.
- [ ] L3 · `feature/library-l3` — bookshelf, generated covers, filters and continue reading.
- [ ] L4 · `feature/library-l4` — admin editor, uploads, publication controls and aggregate counts.
- [ ] L5 · `feature/library-l5` — offline sync, accessibility and operator guide.

Keep public mode off by default. Do not bundle any edition until its exact source and reuse rights have been checked.

## L1 handoff

Local verification passed all 154 tests in one `mvn clean test` run, including nine library tests. H2, synthetic text and mocked S3 writes were used. Live Neon and S3 verification remain outstanding.

- [x] Install the five tables through `LibrarySchema` during startup. One reading position per user, day and book feeds the existing journey. The newest position is the resume point.
- [x] Use `LibraryCatalogService` for drafts and publication. A private draft stays with its owner. Public mode defaults to false and never overrides the private lock.
- [x] Use `LibraryImportService.prepare` for UTF-8 HTML, Markdown or EPUB. The input limit is 16 MiB and the expanded EPUB limit is 32 MiB. The target is 1,800 words per chunk.
- [x] Store a chapter array in `manifest.json`, token postings in `index.json` and numbered chunks in `1.html`, `2.html` and so on under `library-books/<uuid>/`. Bundled files belong under `src/main/resources/`, outside static assets.
- [x] Private S3 storage uses `LIBRARY_S3_ENDPOINT` (HTTPS), `LIBRARY_S3_BUCKET`, `LIBRARY_S3_KEY`, `LIBRARY_S3_SECRET` and optional `LIBRARY_S3_REGION` (default `us-east-1`). L4 should check `uploadsEnabled()` before exposing upload actions.
- [ ] After approval, start L2a from the reviewed L1 changes. Add reader routes around `LibraryReadingService`, deriving users from the session. Allow anonymous published reads only when `LIBRARY_PUBLIC_MODE=true`. Keep reading writes authenticated.
- [ ] Later phases must keep highlights anchored by normalized quote, prefix, suffix and chunk ID. No cash awards, offset anchors or full book text in PostgreSQL.
