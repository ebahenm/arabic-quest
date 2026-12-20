<!-- Deployment, publication and offline operation of the House of Wisdom library. -->
# بيت الحكمة · House of Wisdom

Open `/library/index.html` from the student journey. The reader URL is `/library/reader.html?book=<uuid>`. Admin Home → House of Wisdom manages editions.

## Access and publication

Leave `LIBRARY_PUBLIC_MODE=false` for authenticated access. Setting it to `true` opens published library pages and read APIs to guests. Private editions, user data and writes still require the appropriate account. The server checks access for the book, chunks, search and synchronization.

Before publishing, save the draft and verify all four fields against the **exact electronic edition**, including the تحقيق.

1. Choose `PUBLIC_DOMAIN`, `OPEN_ELECTRONIC_LICENSE` or `WRITTEN_PERMISSION` for `licenseType`.
2. Enter a valid HTTP(S) `sourceUrl` for the source or rights evidence.
3. Record the editor, edition and basis for reuse in `editionNote`.
4. Review the evidence and explicitly set `licenseVerifiedByAdmin=true`.

The server validates these fields and rejects changes since review. Checking rights is the administrator's responsibility. A `PRIVATE_PERSONAL_ONLY` edition can omit the URL and verification. It stays owner-only and cannot be converted or published.

## Storage

- **Classpath** serves bundled objects from `src/main/resources/library-books/<uuid>/`, outside the public static tree.
- **S3-compatible storage** holds admin uploads in a private bucket under `library-books/<uuid>/`. Supply `LIBRARY_S3_ENDPOINT` (HTTPS), `LIBRARY_S3_BUCKET`, `LIBRARY_S3_KEY` and `LIBRARY_S3_SECRET` through the deployment environment. `LIBRARY_S3_REGION` defaults to `us-east-1`. Missing configuration disables uploads. Do not use Render's local disk for persistent uploads.
- Admin preview accepts EPUB, HTML or Markdown up to 16 MiB. Check the stripped tags and text sample before saving. PostgreSQL holds metadata, chapter ranges and reader state. Book bodies and token indexes stay in object storage.

## Add a bundled starter edition

1. Verify the rights before committing any text. Assign a fresh UUID for this edition. In a local preparation tool, call `LibraryImportService.prepare(filename, bytes)` on the approved file.
2. Under the classpath directory above, serialize `prepared.chapters()` to `manifest.json` and `prepared.index()` to `index.json` with Jackson. Write the strings from `prepared.chunks()` as UTF-8 `1.html`, `2.html`, etc. Keep the order and IDs unchanged.
3. Build the application with those resources. From a one-time trusted Spring task call `LibraryCatalogService.registerBundled(admin, id, metadata, evidence)` with the actual owning administrator. Registration creates a draft. Files alone are not automatically registered. Skip IDs already in the catalog.
4. Review and publish the draft in Admin Home. Verify a student can open the first and last chapter and find a word via search. Use a new UUID for a replacement edition to preserve existing anchors.

## Offline reading and accessibility

Use HTTPS or localhost with a service worker, Cache Storage and IndexedDB. Signed-in readers automatically cache opened chapters. In Reader settings, **Save book for offline** downloads all chunks. Wait for the full count. The size reports stored chapter text in MiB. Switching it off removes the cached chunks. Opening a chapter caches it again. Search needs a connection.

Pending progress, bookmarks and highlights sync when the library reconnects or reopens under the same account. Sync uses server receipt time for the reading day and never pays cash. Stay signed in on a trusted device. Logout blocks offline reopening but leaves account-scoped data on disk. Clear site data to erase all copies after syncing. Browser eviction or clearing data can erase unsent changes.

Use Tab to reveal skip links, ← and → to turn pages, B for bookmarks, T for contents, F for focus and Esc to close. Reduced motion suppresses page and ribbon animation. Run `node --test src/test/js/library-contrast.test.mjs src/test/js/library-anchors.test.mjs` for theme contrast and quote matching.
