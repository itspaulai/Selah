# Full Bible data

This feature ports the offline-reader workflow and Bible assets from Slovo Android 1.7. The compressed assets contain the unmodified JSON from the supplied Slovo archive:

| Asset | Edition | Source in Slovo |
| --- | --- | --- |
| `ru.json.gz` | Russian Synodal Bible, rst78 | [onlydotbible/rst](https://github.com/onlydotbible/rst), `usfm/rst78` |
| `en.json.gz` | King James Version | [scrollmapper/bible_databases](https://github.com/scrollmapper/bible_databases), `formats/json/KJV.json` |
| `es.json.gz` | Reina-Valera 1909 | [scrollmapper/bible_databases](https://github.com/scrollmapper/bible_databases), `formats/json/SpaRV.json` |
| `map.json.gz` | Synodal-to-Western verse numbering table | Slovo's bundled `map.json`; used for favorites, not to change the printed reference |

Slovo's source notes describe these texts as public-domain editions. The published editions are distinct from any modern revised translations. Books, chapters, and verse numbers are taken from the bundled data. Imported USFM uses its own numbering and does not inherit the mapping between the bundled editions. USFM import extracts verse text; it is not a full USFM typesetter. The app does not download the corpora and does not need `INTERNET` permission.

To reproduce the compressed assets from the Slovo archive: `gzip -n -9 -c slovo/app/src/main/assets/bibles/ru.json > app/src/main/assets/slovo/ru.json.gz` (repeat for `en.json`, `es.json`, and `map.json`).
