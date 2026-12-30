#!/usr/bin/env python3
"""Android texts, made from the .strings files of the iPhone app. Those files stay the only source.

    tools/strings2android.py           write android/core/ui/src/main/res/values*/strings_<table>.xml and xml/locales_config.xml
    tools/strings2android.py --check   write nothing; exit 1 when a file is missing, out of date or left over, or a text is not translated

"peakHold" of Spectrum.strings becomes R.string.spectrum_peak_hold. Placeholders: %@ becomes %s, %1$@ becomes %1$s, %d stays.
"""
import re
import sys

from l10n import RES, ROOT, SPEC, TABLES, load, specs

OUT = ROOT / "android/core/ui/src/main/res"
FOLDERS = {"en": "values", "es-419": "values-b+es+419", "pt-BR": "values-pt-rBR", "pt-PT": "values-pt-rPT",
           "zh-Hans": "values-b+zh+Hans", "zh-Hant": "values-b+zh+Hant", "he": "values-iw", "id": "values-in"}
# Where a translation names the iPhone, Android says "phone". The longer spelling first: Greek changes the word with its article.
PHONE = {"de": [("iPhone", "Smartphone")], "el": [("του iPhone", "του τηλεφώνου"), ("iPhone", "τηλέφωνο")],
         "pt-BR": [("iPhone", "celular")], "pt-PT": [("iPhone", "telemóvel")]}
HEAD = '<?xml version="1.0" encoding="utf-8"?>\n<!-- Made by tools/strings2android.py from {}. Do not edit. -->\n'


def folder(language):
    return FOLDERS.get(language, f"values-{language}")


def name(table, key):
    return f"{table}_" + re.sub(r"(?<!^)(?=[A-Z])", "_", key).lower()


def text(source):
    """One text in the spelling of Android resources."""
    out = re.sub(r"\\(.)", r"\1", source)
    if specs(out):      # only then Android reads the text as a format
        parts, last = [], 0
        for match in SPEC.finditer(out):
            parts += [out[last:match.start()].replace("%%", "%").replace("%", "%%"), match[0].replace("@", "s")]
            last = match.end()
        out = "".join(parts) + out[last:].replace("%%", "%").replace("%", "%%")
    out = out.replace("\\", "\\\\").replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    out = out.replace("'", "\\'").replace('"', '\\"').replace("\n", "\\n")
    return "\\" + out if out[0] in "@?" else out


def on_android(language, source):
    for apple, word in PHONE.get(language, []):
        source = source.replace(apple, word)
    return source


def tables(language):
    """(prefix, file, key as Android sees it) of every table; the microphone text comes last and joins the App table."""
    for table in TABLES:
        yield table.lower(), f"{table}.strings", None
    yield "app", "InfoPlist.strings", {"NSMicrophoneUsageDescription": "microphoneUsage"}


def build():
    """Every file that has to exist, as path -> content, and what is wrong with the source."""
    files, problems = {}, []
    languages = sorted(path.stem for path in RES.glob("*.lproj"))
    for language in languages:
        rows = {}
        for prefix, source, renamed in tables(language):
            english, notes = load(RES / "en.lproj" / source)
            path = RES / f"{language}.lproj" / source
            texts = {key: on_android(language, value) for key, value in load(path)[0].items()} if path.exists() else {}
            lines = rows.setdefault(prefix, [])
            for key in english:
                if not texts.get(key, "").strip():
                    problems.append(f"{language}: no text for {key} of {source}")
                    continue
                if specs(texts[key]) != specs(english[key]):
                    problems.append(f"{language}: other placeholders in {key} of {source}")
                    continue
                if re.search("iPhone|iPad", texts[key]):
                    problems.append(f"{language}: {key} of {source} names an Apple device; add a word to PHONE")
                    continue
                if language == "en" and notes[key]:
                    lines.append("    <!-- " + re.sub(r"--+", "-", notes[key]) + " -->")
                plain = "" if specs(english[key]) or "%" not in texts[key] else ' formatted="false"'
                lines.append(f'    <string name="{name(prefix, (renamed or {}).get(key, key))}"{plain}>{text(texts[key])}</string>')
        for prefix, lines in rows.items():
            head = HEAD.format(f"{language}.lproj/{prefix.capitalize()}.strings")
            files[OUT / folder(language) / f"strings_{prefix}.xml"] = f"{head}<resources>\n" + "\n".join(lines) + "\n</resources>\n"
    ordered = ["en"] + [language for language in languages if language != "en"]
    files[OUT / "xml/locales_config.xml"] = (
        HEAD.format("the list of languages") + '<locale-config xmlns:android="http://schemas.android.com/apk/res/android">\n'
        + "".join(f'    <locale android:name="{language}" />\n' for language in ordered) + "</locale-config>\n")
    return files, problems


def main(arguments):
    if arguments not in ([], ["--check"]):
        sys.exit(__doc__)
    files, problems = build()
    leftover = [path for path in OUT.glob("values*/strings_*.xml") if path not in files]
    if arguments:
        problems += [f"out of date: {path.relative_to(ROOT)}" for path, content in files.items()
                     if not path.exists() or path.read_text(encoding="utf-8") != content]
        problems += [f"left over: {path.relative_to(ROOT)}" for path in leftover]
    else:
        for path in leftover:
            path.unlink()
        for path, content in files.items():
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(content, encoding="utf-8")
    print("\n".join(problems[:40]) or "", end="\n" if problems else "")
    print(f"{len(files) - 1} files of texts, {len(problems)} problems")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
