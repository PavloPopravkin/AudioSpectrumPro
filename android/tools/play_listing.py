#!/usr/bin/env python3
"""Texts of the Google Play listing, made from the App Store texts. Those stay the source.

    android/tools/play_listing.py            write android/store/listing/<Play language>/{title,short,full}.txt
    android/tools/play_listing.py --check    write nothing; exit 1 when a file is missing, out of date or left over, a limit
                                             is broken, or a text names something Android has not
    android/tools/play_listing.py --online   compare PLAY below with the page of Google

title = `name` of AppStore/listing/texts/<language>.json. full = its `description` with the words of android/store/texts.json:
`swap` replaces a sentence about the iPhone by one for Android, `note` is the last paragraph. `short` has no source on the
App Store and stands in android/store/texts.json. The keywords have no field on Play, they are in the first sentence of `full`.
"""
import html
import json
import re
import sys
import unicodedata
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SOURCE = ROOT / "AppStore/listing/texts"
CAPTIONS = ROOT / "AppStore/listing/captions"
WORDS = ROOT / "android/store/texts.json"
OUT = ROOT / "android/store/listing"
LIMITS = {"title": 30, "short": 80, "full": 4000}

# "View list of available languages" on this page, read on 30 December 2026.
PAGE = "https://support.google.com/googleplay/android-developer/answer/9844778?hl=en"
PLAY = set("""
af sq am ar hy-AM az-AZ bn-BD eu-ES be bg my-MM ca zh-HK zh-CN zh-TW hr cs-CZ da-DK nl-NL en-AU en-CA en-US en-GB en-IN en-SG
en-ZA et fil fi-FI fr-CA fr-FR gl-ES ka-GE de-DE el-GR gu iw-IL hi-IN hu-HU is-IS id it-IT ja-JP kn-IN kk km-KH ko-KR ky-KG
lo-LA lv lt mk-MK ms-MY ms ml-IN mr-IN mn-MN ne-NP no-NO fa fa-AE fa-AF fa-IR pl-PL pt-BR pt-PT pa ro rm ru-RU sr si-LK sk sl
es-419 es-ES es-US sw sv-SE ta-IN te-IN th tr-TR uk ur vi
""".split())

# App Store language -> Play language, where the two are not spelled alike.
CODES = {
    "ar-SA": "ar", "cs": "cs-CZ", "da": "da-DK", "el": "el-GR", "es-MX": "es-419", "fi": "fi-FI", "gu-IN": "gu", "he": "iw-IL",
    "hi": "hi-IN", "hu": "hu-HU", "it": "it-IT", "ja": "ja-JP", "ko": "ko-KR", "no": "no-NO", "pa-IN": "pa", "pl": "pl-PL",
    "ru": "ru-RU", "sl-SI": "sl", "sv": "sv-SE", "tr": "tr-TR", "ur-PK": "ur", "zh-Hans": "zh-CN", "zh-Hant": "zh-TW",
}
# Play has no listing in Odia. The app itself speaks it; people who use the store in Odia see the default language, English.
NOT_ON_PLAY = {"or-IN"}

APPLE = re.compile(r"iphone|\bipad|\bios\b|app\s?store|\bsiri\b|airpods?|airplay|carplay|apple|voiceover|testflight|face id|\bmac\b"
                   r"|айфон|айпад|آيفون|آيباد|آئی فون|אייפון|אייפד|आईफ़ोन|आयफोन|アイフォン|아이폰|苹果|蘋果", re.I)
# Play takes no words about price or rank in the title and the short text.
PROMOTION = re.compile(
    r"\bfree\b|gratis|gr[aá]tis|gratuit|de franc|kostenlos|zdarma|zadarmo|besplat|brezplač|maksuton|ingyen|bezpłat|darmow|percuma|ücretsiz"
    r"|miễn phí|δωρεάν|бесплат|безплат|безкошт|مجان|مفت|חינם|বিনামূল্যে|મફત|मुफ़्त|मोफत|ಉಚಿತ|സൗജന്യ|ਮੁਫ਼ਤ|இலவச|ఉచిత|ฟรี|無料|무료|免费|免費"
    r"|\bbest\b|\btop\b|\bnew\b|\bsale\b|[#№]\s?1|\bno\.? ?1\b|лучш|найкращ|\bbeste\b|mejor|meilleur|miglior|melhor|najlep|最佳|最好|最高", re.I)


def play_code(language):
    return CODES.get(language, language)


def made():
    """{Play language: {title, short, full}} and what is wrong with the sources."""
    words, texts, faults = json.loads(WORDS.read_text("utf-8")), {}, []
    for path in sorted(SOURCE.glob("*.json")):
        language = path.stem
        if language in NOT_ON_PLAY:
            continue
        if language not in words:
            faults.append(f"{language}: no words for Android in {WORDS.relative_to(ROOT)}")
            continue
        source, own = json.loads(path.read_text("utf-8")), words[language]
        full = source["description"]
        for old, new in own["swap"]:
            if full.count(old) != 1:
                faults.append(f"{language}: found {full.count(old)} times and not once: {old}")
            full = full.replace(old, new)
        texts[play_code(language)] = {"title": source["name"], "short": own["short"], "full": f"{full}\n\n{own['note']}"}
    faults += [f"{language}: words for Android, but no App Store text" for language in words if not (SOURCE / f"{language}.json").exists()]
    return texts, faults


def problems(language, texts):
    if language not in PLAY:
        yield f"{language}: not a listing language of Play"
    for field, text in texts.items():
        where = f"{language}/{field}"
        if not text.strip():
            yield f"{where}: empty"
        if len(text) > LIMITS[field]:
            yield f"{where}: {len(text)} characters, {LIMITS[field]} are allowed"
        if found := APPLE.search(text):
            yield f"{where}: names {found[0]}"
        if any(unicodedata.category(sign) in ("So", "Cs", "Co") for sign in text):
            yield f"{where}: an emoji or a symbol"
        if field == "full":
            continue
        if found := PROMOTION.search(text):
            yield f"{where}: Play refuses the word {found[0]}"
        if "\n" in text or text != text.strip() or re.search(r"[!?.,*★☆]{2}|!", text):
            yield f"{where}: a line break, a space at the edge or a shout"


def online():
    request = urllib.request.Request(PAGE, headers={"User-Agent": "Mozilla/5.0"})
    page = html.unescape(urllib.request.urlopen(request, timeout=30).read().decode("utf-8"))
    part = page[page.index("in the following languages"):]
    part = re.sub(r"<[^>]+>", " ", part[:part.index("human translation")])
    found = set(re.findall(r"–\s*([a-z]{2,3}(?:-(?:[A-Z]{2}|\d{3}))?)\b", part))
    print("only on the page:", sorted(found - PLAY) or "nothing", "| only here:", sorted(PLAY - found) or "nothing")
    return found != PLAY


def main():
    if "--online" in sys.argv:
        return online()
    texts, faults = made()
    for language, own in texts.items():
        faults += problems(language, own)
    for path in sorted(CAPTIONS.glob("*.json")):
        faults += [f"captions/{path.stem}: names {found[0]}" for text in json.loads(path.read_text("utf-8")).values() if (found := APPLE.search(text))]
    files = {OUT / language / f"{field}.txt": text + "\n" for language, own in texts.items() for field, text in own.items()}
    if "--check" in sys.argv:
        faults += [f"{path.relative_to(ROOT)}: missing or out of date" for path, text in files.items()
                   if not path.exists() or path.read_text("utf-8") != text]
        faults += [f"{path.relative_to(ROOT)}: left over" for path in OUT.rglob("*") if path.is_file() and path not in files]
    elif not faults:
        for path, text in files.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text, "utf-8")
    print("\n".join(faults) or f"{len(texts)} languages, longest text {max(len(own['full']) for own in texts.values())} characters. "
          f"Not on Play: {', '.join(sorted(NOT_ON_PLAY))}")
    return bool(faults)


if __name__ == "__main__":
    sys.exit(main())
