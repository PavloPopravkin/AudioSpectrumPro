#!/usr/bin/env python3
"""Interface texts. Source: AudioSpectrumPro/Resources/<language>.lproj/<Table>.strings, English is the original.

    tools/l10n.py gen      write the typed accessors AudioSpectrumPro/L10n/<Table>Strings.swift from English
    tools/l10n.py check    every language of the project is there, with every key, the same placeholders, nothing empty; exit 1 if not
    tools/l10n.py missing LANG   print the English lines LANG does not have yet, ready to translate

Placeholders: %d whole number, %@ text, %.1f is not used (numbers are formatted by Fmt and passed as %@).
With two or more use %1$@ %2$@ so that a translation can change the order.
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES, OUT = ROOT / "AudioSpectrumPro/Resources", ROOT / "AudioSpectrumPro/L10n"
PROJECT = ROOT / "AudioSpectrumPro.xcodeproj/project.pbxproj"
LINE = re.compile(r'^"((?:[^"\\]|\\.)*)"\s*=\s*"((?:[^"\\]|\\.)*)";$')
SPEC = re.compile(r"%(?:(\d)\$)?([d@])")
TABLES = ["App", "Spectrum", "Levels", "Room", "Tuner", "Generator"]
WORDS = {"default", "in", "is", "as", "repeat", "continue", "self", "switch", "case", "return", "for", "do", "left?"}


def load(path):
    texts, notes, note = {}, {}, ""
    for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
        line = line.strip()
        if not line:
            continue
        if line.startswith("/*") and line.endswith("*/"):
            note = line[2:-2].strip()
            continue
        match = LINE.match(line)
        if not match:
            sys.exit(f"{path}:{number}: not a \"key\" = \"text\"; line: {line}")
        key, text = match.groups()
        if key in texts:
            sys.exit(f"{path}:{number}: key {key} twice")
        texts[key], notes[key] = text, note
        note = ""
    return texts, notes


def specs(text):
    text = text.replace("%%", "")
    return sorted((int(n or i + 1), kind) for i, (n, kind) in enumerate(SPEC.findall(text)))


def generate():
    OUT.mkdir(exist_ok=True)
    for table in TABLES:
        path = RES / "en.lproj" / f"{table}.strings"
        if not path.exists():
            continue
        texts, _ = load(path)
        rows = []
        for key, text in texts.items():
            if not re.fullmatch(r"[a-z][A-Za-z0-9]*", key):
                sys.exit(f"{path}: key {key} must be lowerCamelCase")
            name = f"`{key}`" if key in WORDS else key
            rows.append(f"    /// {text}")
            args = [kind for _, kind in specs(text)]
            if args:
                kinds = {"d": "Int", "@": "String"}
                params = ", ".join(f"_ a{i}: {kinds[k]}" for i, k in enumerate(args))
                rows.append(f"    func {name}({params}) -> String {{ table.format(\"{key}\", {', '.join(f'a{i}' for i in range(len(args)))}) }}")
            else:
                rows.append(f"    var {name}: String {{ table[\"{key}\"] }}")
        body = "\n".join(rows)
        (OUT / f"{table}Strings.swift").write_text(
            f"//  Made by tools/l10n.py from Resources/en.lproj/{table}.strings. Do not edit.\n\n"
            f"struct {table}Strings {{\n    let table: StringTable\n\n{body}\n}}\n", encoding="utf-8")


def lost():
    """What the project counts on and the folder does not have. The app drops such a language from its menu without a word."""
    regions = re.search(r"knownRegions = \((.*?)\);", PROJECT.read_text(encoding="utf-8"), re.S)
    languages = [r.strip(' \t"') for r in regions[1].replace("\n", "").split(",")] if regions else []
    if not languages:
        sys.exit(f"{PROJECT}: no list of languages (knownRegions)")
    return ([f"{l}.lproj: the whole language is missing" for l in languages if l and l != "Base" and not (RES / f"{l}.lproj").is_dir()]
            + [f"en.lproj/{t}: the whole table is missing" for t in TABLES + ["InfoPlist"] if not (RES / "en.lproj" / f"{t}.strings").exists()])


def check():
    gone = lost()
    for problem in gone:
        print(problem)
    bad = len(gone)
    for table in TABLES + ["InfoPlist"]:
        source = RES / "en.lproj" / f"{table}.strings"
        if not source.exists():
            continue
        english, _ = load(source)
        for folder in sorted(RES.glob("*.lproj")):
            path = folder / f"{table}.strings"
            texts = load(path)[0] if path.exists() else {}
            problems = [f"missing {k}" for k in english if k not in texts]
            problems += [f"unknown {k}" for k in texts if k not in english]
            problems += [f"empty {k}" for k, v in texts.items() if not v.strip()]
            problems += [f"placeholders differ in {k}: {texts[k]}" for k in english if k in texts and specs(texts[k]) != specs(english[k])]
            for p in problems[:8]:
                print(f"{folder.name}/{table}: {p}")
            if len(problems) > 8:
                print(f"{folder.name}/{table}: and {len(problems) - 8} more")
            bad += len(problems)
    print(f"{len(list(RES.glob('*.lproj')))} languages, {bad} problems")
    return bad


def missing(language):
    for table in TABLES + ["InfoPlist"]:
        source, path = RES / "en.lproj" / f"{table}.strings", RES / f"{language}.lproj" / f"{table}.strings"
        if not source.exists():
            continue
        english, notes = load(source)
        have = load(path)[0] if path.exists() else {}
        rows = [k for k in english if k not in have]
        if rows:
            print(f"// {table}.strings")
            for key in rows:
                print((f"/* {notes[key]} */\n" if notes[key] else "") + f'"{key}" = "{english[key]}";')


if __name__ == "__main__":
    command = sys.argv[1] if len(sys.argv) > 1 else ""
    if command == "gen":
        generate()
    elif command == "check":
        sys.exit(1 if check() else 0)
    elif command == "missing" and len(sys.argv) == 3:
        missing(sys.argv[2])
    else:
        sys.exit(__doc__)
