# Site of Audio Spectrum Pro

The site is static. `AppStore/site/` is generated: change the files here and build again, never edit the output.

```
python3 build.py                          # writes AppStore/site
python3 build.py --check                  # lists missing texts, long titles and wrong links
python3 build.py --preview ar --out DIR   # also builds an unfinished language, for a look
```

Python 3.9 or later, no packages.

## What is where

- `site.json`: address, App Store id, languages, the date for the sitemap.
- `texts/<lang>.json`: all words. `en.json` is the source, every other file has the same keys.
- `templates/`: one file per page, and the parts they share. `{{key}}` is a text, `{{=name}}` calls `f_name` in `build.py`, `{{>part}}` inserts a part.
- `css/site.css`, `js/site.js`: styles and the instruments. The colors are those of the app, `Palette.swift`. `--r0` to `--r9` are the frequency colors for text and thin lines, `--f0` to `--f9` for large areas.
- `static/`: copied to `/assets` as it is: fonts, App Store badges, share images.
- `tools/share-images.cjs`: draws the share images again after a change of the look (needs Node and Playwright).

## A new language

Copy `texts/en.json` to `texts/<code>.json` (the codes are in `site.json`) and translate the values. A language is published when 95 % of its texts exist; a missing text falls back to English. Below that it is held back, and nothing links to it.

A language that is already in `AppStore/site` cannot get lost that way: `build.py` stops and `--check` fails when its file is gone or less than 95 % complete. To take a language down on purpose, delete its folder in `AppStore/site` first.

- Plain words. `home.h1` has seven words at most.
- Straight quotes, no long dashes, no arrows.
- `[words](room)` is a link: translate the words, keep the part in brackets.
- A page title (`*.meta.title`) takes at most 60 places and a description (`*.meta.desc`) 155, because search results cut the rest. A Chinese, Japanese or Korean character takes two. `--check` fails on a longer line and on a line whose links differ from English.
- `unit.cents` holds the forms of one word: `cent|cents`, or `one|few|many` where the language has three.
- `*.meta.title` stays under 70 characters, `*.meta.desc` under 170. Use the words people type into a search.
- The names of tabs must match the app in the same language.

## Screenshots

The pages are complete without them. Put iPhone screenshots (1320 x 2868, WebP, under 1 MB) into `static/screens/<lang>/<tab>.webp`, where the tab is `spectrum`, `levels`, `room`, `tuner` or `generator`, and build. A language without its own screenshots takes the English ones. The home page shows them together in one band, each instrument page shows its own.

## What the server must do

- Serve the folder; `/privacy`, `/privacy/` and `/privacy.html` all have to answer, the same for `support` and `terms`. The files for all three forms are in the output.
- `404.html` as the error page.
- HTTPS: browsers give the microphone to secure pages only. If there is a `Permissions-Policy`, it must allow `microphone=(self)`.
- `/_a/` is the analytics on the same domain.
- Files under `/assets` can be cached for long: styles and scripts carry a version in the address. HTML should be checked on every visit.
