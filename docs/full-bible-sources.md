# Full Bible data

This feature ports the offline-reader workflow and Bible assets from Slovo Android 1.7. The compressed assets contain the unmodified JSON from the supplied Slovo archive:

| Asset | Edition | Source in Slovo |
| --- | --- | --- |
| `ru.json.gz` | Russian Synodal Bible, rst78 | [onlydotbible/rst](https://github.com/onlydotbible/rst), `usfm/rst78` |
| `en.json.gz` | King James Version | [scrollmapper/bible_databases](https://github.com/scrollmapper/bible_databases), `formats/json/KJV.json` |
| `es.json.gz` | Reina-Valera 1909 | [scrollmapper/bible_databases](https://github.com/scrollmapper/bible_databases), `formats/json/SpaRV.json` |
| `fr.json.gz` | Sainte Bible libre pour le monde (`frasbl`, modern French) | [eBible.org](https://ebible.org/details.php?id=frasbl), `frasbl_usfm.zip` (81 books, Public Domain) |
| `fr_lsg.json.gz` | Louis Segond 1910 (`fraLSG`, classic French) | [eBible.org](https://ebible.org/details.php?id=fraLSG), `fraLSG_usfm.zip` (66 books, Public Domain) |
| `map.json.gz` | Synodal-to-Western verse numbering table | Slovo's bundled `map.json`; used for favorites, not to change the printed reference |

Slovo's source notes describe the bundled Russian, English, and Spanish texts as public-domain editions. The two added French editions are both Public Domain on eBible.org: **Sainte Bible libre pour le monde (`frasbl`)** (modern French; note eBible.org marks it as an in-progress draft under proofreading) and **Louis Segond 1910 (`fraLSG`)** (classic French matching Selah's daily-verse `LSG` translation). Modern copyrighted French translations such as **Segond 21** (`© 2007 Société Biblique de Genève`) cannot be bundled offline without explicit publisher licensing (users can still import a licensed personal copy via USFM/ZIP). Books, chapters, and verse numbers are taken from the bundled data. Imported USFM uses its own numbering and does not inherit the mapping between the bundled editions. USFM import extracts verse text; it is not a full USFM typesetter. The app does not download the corpora and does not need `INTERNET` permission.

To reproduce the compressed assets from the Slovo archive: `gzip -n -9 -c slovo/app/src/main/assets/bibles/ru.json > app/src/main/assets/slovo/ru.json.gz` (repeat for `en.json`, `es.json`, and `map.json`). For `fr.json.gz` and `fr_lsg.json.gz`, convert `https://ebible.org/Scriptures/frasbl_usfm.zip` and `https://ebible.org/Scriptures/fraLSG_usfm.zip` into the same JSON schema (preferring `\toc2` when `\h` is all-caps) and gzip deterministically (`gzip -n -9`).
