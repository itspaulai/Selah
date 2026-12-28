# Full Bible data

This feature ports the offline-reader workflow and Bible assets from Slovo Android 1.7. The compressed assets contain the unmodified JSON from the supplied Slovo archive:

| Asset | Edition | Source in Slovo |
| --- | --- | --- |
| `ru.json.gz` | Russian Synodal Bible, rst78 | [onlydotbible/rst](https://github.com/onlydotbible/rst), `usfm/rst78` |
| `en.json.gz` | King James Version | [scrollmapper/bible_databases](https://github.com/scrollmapper/bible_databases), `formats/json/KJV.json` |
| `es.json.gz` | Reina-Valera 1909 | [scrollmapper/bible_databases](https://github.com/scrollmapper/bible_databases), `formats/json/SpaRV.json` |
| `fr.json.gz` | Sainte Bible libre pour le monde (`frasbl`, modern French) | [eBible.org](https://ebible.org/details.php?id=frasbl), `frasbl_usfm.zip` (81 books, Public Domain) |
| `fr_lsg.json.gz` | Louis Segond 1910 (`fraLSG`, classic French) | [eBible.org](https://ebible.org/details.php?id=fraLSG), `fraLSG_usfm.zip` (66 books, Public Domain) |
| `bg.json.gz` | Bulgarian Bible 1940 (`BULG`, Protestant Bulgarian) | [bible4u.net](https://bible4u.net/en/download), `BULG_xml.zip` (66 books, Public Domain) |
| `map.json.gz` | Synodal-to-Western verse numbering table | Slovo's bundled `map.json`; used for favorites, not to change the printed reference |

Slovo's source notes describe the bundled Russian, English, and Spanish texts as public-domain editions. The two added French editions are both Public Domain on eBible.org: **Sainte Bible libre pour le monde (`frasbl`)** (modern French; note eBible.org marks it as an in-progress draft under proofreading) and **Louis Segond 1910 (`fraLSG`)** (classic French matching Selah's daily-verse `LSG` translation). Modern copyrighted French translations such as **Segond 21** (`© 2007 Société Biblique de Genève`) cannot be bundled offline without explicit publisher licensing (users can still import a licensed personal copy via USFM/ZIP).

For Bulgarian, **`bg.json.gz`** bundles the Public Domain **Bulgarian Bible 1940 (`BULG`, Protestant Bulgarian, 66 books)** from `bible4u.net`, selected for alignment with Protestant/Evangelical readers and with Selah's existing daily-verse `ББ40` corpus. Modern Bulgarian editions (`ББД 2015`, `СБП 2013`, `Верен`) and `bibliata.com`'s cleaner digitized `BG1940` edition are copyrighted (`All rights reserved`) and cannot be bundled without written publisher permission. Note a known data caveat: the legacy Public Domain `BULG` dump (originating from BibleDatabase) contains ~97 truncated verses (for example `Битие 1:7` and `Битие 5:1`) and 12 missing verses compared with KJV; the biblical wording is kept unmodified in accordance with `bible4u.net`'s distribution note.

Books, chapters, and verse numbers are taken from the bundled data. Imported USFM uses its own numbering and does not inherit the mapping between the bundled editions. USFM import extracts verse text; it is not a full USFM typesetter. The app does not download the corpora and does not need `INTERNET` permission.

To reproduce the compressed assets from the Slovo archive: `gzip -n -9 -c slovo/app/src/main/assets/bibles/ru.json > app/src/main/assets/slovo/ru.json.gz` (repeat for `en.json`, `es.json`, and `map.json`). For `fr.json.gz` and `fr_lsg.json.gz`, convert `https://ebible.org/Scriptures/frasbl_usfm.zip` and `https://ebible.org/Scriptures/fraLSG_usfm.zip` into the same JSON schema (preferring `\toc2` when `\h` is all-caps) and gzip deterministically (`gzip -n -9`). For `bg.json.gz`, convert `BULG.xml` inside `https://bible4u.net/static/bible_files/xml/BULG_xml.zip` (mapping `bnumber` 1–66 to canonical USFM IDs `GEN`–`REV`, collapsing whitespace, normalizing NFC) and gzip deterministically (`gzip -n -9`).
