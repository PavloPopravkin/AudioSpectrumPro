#!/usr/bin/env python3
"""Builds the public site from templates and texts. Standard library only.

    python3 AppStore/site-src/build.py                    write AppStore/site
    python3 AppStore/site-src/build.py --check            only report missing and unknown texts, long titles, wrong links and lost languages
    python3 AppStore/site-src/build.py --preview ar he --out /tmp/site
                                                          also build unfinished languages, with English in the gaps

See README.md beside this file.
"""
import argparse, hashlib, html, json, math, re, shutil, sys, unicodedata
from pathlib import Path

HERE = Path(__file__).resolve().parent
SITE = json.loads((HERE / "site.json").read_text("utf-8"))
DOMAIN, LANGUAGES = SITE["domain"], SITE["languages"]
STORE = f"https://apps.apple.com/app/id{SITE['app_id']}"

# id: (address, template). The order is the order in the sitemap.
PAGES = {
    "home": "", "spectrum": "spectrum-analyzer", "levels": "sound-level-meter", "room": "rt60",
    "gen": "tone-generator", "tuner": "tuner", "support": "support", "privacy": "privacy", "terms": "terms",
}
GUIDES = {"spectrum": "nav.spectrum", "levels": "nav.levels", "room": "nav.room", "tuner": "nav.tuner", "gen": "nav.generator"}
LEGAL = ("support", "privacy", "terms")
# Texts the scripts in the browser need.
SCRIPT_TEXTS = ("unit.", "live.", "dock.", "levels.w3", "levels.w4", "levels.w5", "levels.w6", "levels.w7", "levels.w8",
                "levels.w9", "levels.w1", "levels.safe", "room.v", "tuner.in_tune", "tuner.flat", "tuner.sharp",
                "tuner.play_something", "tuner.pluck", "gen.tone", "gen.sweep", "gen.pink", "gen.white", "gen.play", "gen.stop")

INSTRUMENTS = {
    "guitar": ["E2", "A2", "D3", "G3", "B3", "E4"], "bass4": ["E1", "A1", "D2", "G2"],
    "bass5": ["B0", "E1", "A1", "D2", "G2"], "ukulele": ["G4", "C4", "E4", "A4"], "violin": ["G3", "D4", "A4", "E5"],
    "viola": ["C3", "G3", "D4", "A4"], "cello": ["C2", "G2", "D3", "A3"], "banjo": ["G4", "D3", "G3", "B3", "D4"],
}


# ---- frequency, colour, note: the same rules as in the app ----

def position(hz):
    return math.log(hz / 20) / math.log(1000)


def hue(hz, ramp="r"):
    """CSS colour of a frequency, following the theme: "r" for text and thin lines, "f" for large areas."""
    place = min(max(position(hz), 0), 1) * 9
    i = min(int(place), 8)
    return f"color-mix(in srgb, var(--{ramp}{i + 1}) {round((place - i) * 100)}%, var(--{ramp}{i}))"


def note_hz(name):
    step = {"C": -9, "D": -7, "E": -5, "F": -4, "G": -2, "A": 0, "B": 2}[name[0]]
    return 440 * 2 ** (step / 12 + int(name[-1]) - 4)


def weighting(hz, kind):
    """A and C weightings of IEC 61672, in dB."""
    f = hz * hz
    c = 12194 ** 2 * f / ((f + 20.6 ** 2) * (f + 12194 ** 2))
    if kind == "C":
        return 20 * math.log10(c) + 0.06
    return 20 * math.log10(c * f / math.sqrt((f + 107.7 ** 2) * (f + 737.9 ** 2))) + 2.0


def demo_levels(t, count):
    """One moment of the made-up music, 0...1 per point of the axis. The same formula runs in site.js."""
    beat = t * 1.6
    root = [55.0, 43.65, 65.41, 49.0][int(beat // 8) % 4]
    third = [1.2, 1.25, 1.25, 1.25][int(beat // 8) % 4]
    since = lambda every, shift=0.0: ((beat - shift) % every) / 1.6
    parts = []
    def tone(hz, level, count, slope):
        for h in range(1, count + 1):
            if hz * h < 18000:
                parts.append((hz * h, level - slope * math.log2(h) - (3 if h % 2 == 0 else 0)))
    tone(root, -7 - 9 * since(1), 9, 9)
    for k, ratio in enumerate((4, 4 * third, 6)):
        tone(root * ratio, -13 - 5 * since(4) - 2 * k, 10, 7)
    melody = [8, 9.6, 12, 10.68, 16, 12, 10.68, 9.6][int(beat * 2) % 8]
    tone(root * melody, -12 - 14 * since(0.5), 8, 8)
    kick, snare, hat = 60 * since(1), 70 * since(2, 1), 110 * since(0.5)
    out = []
    for i in range(count):
        x = i / (count - 1)
        hz = 20 * 1000 ** x
        power = 10 ** ((-52 - 14 * x + 5 * math.sin(i * 1.7) * math.sin(i * 0.61 + t * 9)) / 10)
        for f, level in parts:
            d = math.log2(hz / f) / (0.018 + 3.2 / f)
            if abs(d) < 4:
                power += 10 ** ((level - 6 * d * d) / 10)
        power += 10 ** ((-6 - kick - 22 * math.log2(hz / 58) ** 2) / 10)
        power += 10 ** ((-24 - snare - 5 * math.log2(hz / 3200) ** 2) / 10)
        power += 10 ** ((-28 - hat - 7 * math.log2(hz / 9500) ** 2) / 10)
        out.append(min(max((10 * math.log10(power) + 66) / 66, 0.01), 1))
    return out


# ---- texts ----

# Languages that write 0,4 and not 0.4, the same choice as Intl.NumberFormat makes in the browser.
COMMA = set("ca cs da de el es fi fr hr hu id it nl no pl pt-BR pt-PT ro ru sk sl sv tr uk vi".split())


def width(text):
    """Places a line takes in a list of search results: an ideograph takes two, a mark above or below a letter none."""
    return sum(0 if unicodedata.category(c) in ("Mn", "Me", "Cf") else 2 if unicodedata.east_asian_width(c) in "WF" else 1 for c in text)


class Texts:
    def __init__(self, lang, english):
        path = HERE / "texts" / f"{lang}.json"
        own = json.loads(path.read_text("utf-8")) if path.exists() else {}
        self.lang, self.english = lang, english or own
        self.missing = [k for k in self.english if not own.get(k)]
        self.unknown = [k for k in own if k not in self.english]
        self.all = {**self.english, **{k: v for k, v in own.items() if v}}

    @property
    def complete(self):
        return 1 - len(self.missing) / len(self.english)

    def raw(self, key):
        if key not in self.all:
            raise SystemExit(f"No text '{key}'")
        return self.all[key]

    def plain(self, key):
        return re.sub(r"\[([^\]]+)\]\([^)]+\)", r"\1", self.raw(key))

    def faults(self):
        """What a translation must share with English: search results cut a long line, and a link leads to the same page."""
        out = []
        for key, english in self.english.items():
            for end, limit in ((".meta.title", 60), (".meta.desc", 155)):
                if key.endswith(end) and width(self.plain(key)) > limit:
                    out.append(f"{key} takes {width(self.plain(key))} of {limit} places")
            links = [sorted(re.findall(r"\]\(([^)]+)\)", x)) for x in (self.raw(key), english)]
            if links[0] != links[1]:
                out.append(f"{key} links to {links[0]}, English to {links[1]}")
        return out


# ---- one page ----

class Page:
    def __init__(self, page, texts, languages, version):
        self.id, self.t, self.languages, self.version = page, texts, languages, version
        self.lang = texts.lang
        self.info = LANGUAGES[self.lang]
        self.rtl = self.info.get("dir") == "rtl"

    # addresses
    def href(self, page, lang=None):
        lang = lang or self.lang
        slug = PAGES.get(page, "")
        return ("" if lang == "en" else f"/{lang}") + (f"/{slug}/" if slug else "/")

    # template language
    def render(self, name, mode="", **values):
        source = (HERE / "templates" / f"{name}.html").read_text("utf-8")
        source = re.sub(r"\{\{\?(\w+)\}\}(.*?)\{\{/\1\}\}", lambda m: m[2] if m[1] == mode else "", source, flags=re.S)
        for key, value in values.items():
            source = source.replace(f"%{key}%", value)
        return re.sub(r"\{\{(.+?)\}\}", self._tag, source)

    def _tag(self, m):
        tag = m[1].strip()
        if tag[0] == ">":
            name, *pairs = tag[1:].split()
            return self.render(name, **dict(p.split("=", 1) for p in pairs))
        if tag[0] == "=":
            name, *args = tag[1:].split()
            return getattr(self, "f_" + name)(*args)
        if tag.startswith("href:"):
            return self.href(tag[5:])
        if tag.startswith("icon:"):
            return self.icon(tag[5:])
        if tag.startswith("attr:"):
            return html.escape(self.t.plain(tag[5:]))
        return self.text(tag)

    def text(self, key):
        safe = html.escape(self.t.raw(key), quote=False)
        # a number and its unit stay on one line
        safe = re.sub(r"(\d) (dBA?|dB|kHz|Hz|LUFS|дБА?|кГц|Гц)\b", "\\1\u00a0\\2", safe)
        def link(m):
            target = m[2] if ":" in m[2] else self.href(m[2])
            return f'<a href="{target}">{m[1]}</a>'
        return re.sub(r"\[([^\]]+)\]\(([^)]+)\)", link, safe)

    def icon(self, name):
        svg = (HERE / "icons" / f"{name}.svg").read_text("utf-8").strip()
        return svg.replace("<svg ", f'<svg class="icon icon-{name}" aria-hidden="true" focusable="false" ', 1).replace(' xmlns="http://www.w3.org/2000/svg"', "")

    def number(self, value, digits=None):
        """A number in the decimal style of the language, for text that is there before the script runs."""
        s = f"{value:.{digits}f}" if digits is not None else f"{value:g}"
        return s.replace(".", ",") if self.lang in COMMA else s

    def hz(self, value):
        t = self.t
        if value >= 1000:
            return f"{self.number(value / 1000)}\u00a0{t.raw('unit.khz')}"
        return f"{self.number(value)}\u00a0{t.raw('unit.hz')}"

    # helpers called from templates
    def f_store(self, place):
        badge = self.info.get("badge", "en-us")
        size = re.search(r'width="([\d.]+)(?:px)?" height="([\d.]+)(?:px)?"', (HERE / f"static/badges/white-{badge}.svg").read_text("utf-8"))
        w = round(float(size[1]) * 52 / float(size[2]))
        return (f'<a class="store" href="{STORE}" data-umami-event="app-store-{place}">'
                f'<picture><source srcset="/assets/badges/black-{badge}.svg" media="(prefers-color-scheme: light)">'
                f'<img src="/assets/badges/white-{badge}.svg" width="{w}" height="52" alt="{html.escape(self.t.plain("store.badge"))}"></picture></a>')

    def f_nav(self):
        items = []
        for page, key in GUIDES.items():
            here = ' aria-current="page"' if page == self.id else ""
            items.append(f'<li><a href="{self.href(page)}"{here}>{self.text(key)}</a></li>')
        return "".join(items)

    def f_guides(self):
        items = [f'<li><a href="{self.href(p)}">{self.text(p + ".h1")}{self.icon("arrow-right")}</a></li>'
                 for p in GUIDES if p != self.id]
        return "".join(items)

    def f_languages(self):
        items = []
        for lang in self.languages:
            here = ' aria-current="true"' if lang == self.lang else ""
            rtl = ' dir="rtl"' if LANGUAGES[lang].get("dir") else ""
            items.append(f'<li><a href="{self.href(self.id, lang)}" lang="{lang}" hreflang="{lang}"{rtl}{here} '
                         f'data-umami-event="lang-switch" data-umami-event-to="{lang}">{LANGUAGES[lang]["name"]}</a></li>')
        return "".join(items)

    def f_language_name(self):
        return self.info["name"]

    def f_faq(self, prefix):
        out = []
        for i in range(1, 20):
            if f"{prefix}.faq.{i}.q" not in self.t.english:
                break
            out.append(f'<details{" open" if i == 1 else ""}><summary>{self.text(f"{prefix}.faq.{i}.q")}</summary>'
                       f'<p>{self.text(f"{prefix}.faq.{i}.a")}</p></details>')
        return "".join(out)

    def f_steps(self, prefix):
        return "".join(f'<li>{self.text(f"{prefix}.steps.{i}")}</li>' for i in range(1, 5))

    def f_sections(self, prefix):
        out = []
        for i in range(1, 20):
            if f"{prefix}.{i}.h" not in self.t.english:
                break
            out.append(f'<h2>{self.text(f"{prefix}.{i}.h")}</h2><p>{self.text(f"{prefix}.{i}.p")}</p>')
        return "".join(out)

    def f_axis(self):
        """Labels of the frequency axis, placed like in the app."""
        out = []
        for hz in (50, 100, 200, 500, 1000, 2000, 5000, 10000):
            small = "" if hz in (100, 1000, 10000) else ' class="fine"'
            out.append(f'<span{small} style="left:{position(hz) * 100:.2f}%">{self.hz(hz)}</span>')
        return "".join(out)

    def f_ramp_stops(self, ramp="r"):
        return "".join(f'<stop offset="{i / 9:.4f}" stop-color="var(--{ramp}{i})"/>' for i in range(10))

    def f_live_picture(self):
        levels = demo_levels(2.62, 400)
        points = " ".join(f"{i * 1000 / 399:.1f},{(1 - v) * 400:.1f}" for i, v in enumerate(levels))
        return (f'<svg class="live-still" viewBox="0 0 1000 400" preserveAspectRatio="none" aria-hidden="true">'
                f'<defs><linearGradient id="ramp">{self.f_ramp_stops()}</linearGradient><linearGradient id="ramp-f">{self.f_ramp_stops("f")}</linearGradient></defs>'
                f'<polygon points="0,400 {points} 1000,400" fill="url(#ramp-f)" opacity=".4"/>'
                f'<polyline points="{points}" fill="none" stroke="url(#ramp)" stroke-width="2" vector-effect="non-scaling-stroke"/></svg>')

    def f_advice(self):
        out = []
        for key, hz in (("a", 250), ("b", 2500), ("c", 6300)):
            out.append(f'<li style="--c:{hue(hz)}"><strong>{self.hz(hz)}</strong><div><h3>{self.text(f"advice.{key}.name")}</h3>'
                       f'<p>{self.text(f"advice.{key}.text")}</p></div>'
                       f'<button type="button" class="switch needs-js" aria-pressed="false" data-cut="{key}">'
                       f'{self.text("advice.cut")}<span class="visually-hidden"> {self.hz(hz)}</span></button></li>')
        return "".join(out)

    def f_advice_foot(self):
        """On the home page only: the page about the spectrum needs no link to itself."""
        return self.render("more", page="spectrum", key="advice.link") if self.id == "home" else ""

    def f_level_marks(self):
        return "".join(f'<span style="left:{(v - 30) / 90 * 100:.2f}%">{v}</span>' for v in range(30, 121, 10))

    def f_level_rows(self):
        rows = [(85, 8, "h"), (88, 4, "h"), (91, 2, "h"), (94, 1, "h"), (97, 30, "min"), (100, 15, "min"), (109, 2, "min")]
        t = self.t
        return "".join(f'<tr><th scope="row">{db}\u00a0{t.raw("unit.dba")}</th><td>{n}\u00a0{t.raw("unit." + u)}</td></tr>' for db, n, u in rows)

    def f_rooms(self):
        out = []
        for i, rt in enumerate(("0.4", "0.6", "2.0", "5.0"), 1):
            out.append(f'<label><input type="radio" name="room" value="{i}"{" checked" if i == 3 else ""}>'
                       f'<span>{self.text(f"room.r{i}")}</span><span class="num">{self.number(float(rt), 1)}\u00a0{self.t.raw("unit.s")}</span></label>')
        return "".join(out)

    def f_room_rows(self):
        rows = [(0.2, 0.4), (0.4, 0.6), (0.7, 1.0), (1.0, 1.5), (1.7, 2.2)]
        return "".join(f'<tr><th scope="row">{self.text(f"room.table.{i}")}</th><td>{self.number(a, 1)} - {self.number(b, 1)}\u00a0{self.t.raw("unit.s")}</td></tr>'
                       for i, (a, b) in enumerate(rows, 1))

    def f_ranges(self):
        rows = [(20, 60), (60, 250), (250, 500), (500, 2000), (2000, 5000), (5000, 10000), (10000, 20000)]
        out = []
        for i, (a, b) in enumerate(rows, 1):
            left, right = position(a) * 100, position(b) * 100
            colours = ", ".join(hue(20 * 1000 ** ((left + (right - left) * k / 3) / 100), "f") for k in range(4))
            out.append(f'<tr><th scope="row"><span class="range" dir="ltr">{self.number(a) if b < 1000 or a < 1000 and b < 1000 else self.hz(a)} - {self.hz(b)}</span>'
                       f'<span class="place" dir="ltr" aria-hidden="true"><i style="margin-left:{left:.1f}%;width:{right - left:.1f}%;background:linear-gradient(90deg,{colours})"></i></span></th>'
                       f'<td>{self.text(f"spectrum.map.{i}")}</td></tr>')
        return "".join(out)

    def f_useful(self):
        out = []
        for i, hz in ((2, 40), (1, 50), (3, 440), (4, 1000), (5, 3500), (6, 15000)):
            out.append(f'<tr style="--c:{hue(hz)}"><th scope="row"><button type="button" class="set" data-hz="{hz}">{self.hz(hz)}</button></th>'
                       f'<td>{self.text(f"gen.table.{i}")}</td></tr>')
        return "".join(out)

    def f_strings(self, name):
        """The strings of an instrument, thickest first, as rows that can be plucked."""
        strings = INSTRUMENTS[name]
        detune = [-23, 14, -9, 31, -17, 8]
        out = []
        for i, note in enumerate(strings):
            hz = note_hz(note)
            thick = max(1.5, 5.5 - i * 4 / max(len(strings) - 1, 1))
            out.append(f'<button type="button" class="string" data-note="{note}" data-hz="{hz:.3f}" data-cents="{detune[i % 6]}" '
                       f'aria-pressed="{"true" if i == 0 else "false"}" style="--c:{hue(hz)};--w:{thick:.1f}px" data-umami-event="demo-string">'
                       f'<span class="string-note">{note[0]}<sub>{note[-1]}</sub></span><span class="string-line" aria-hidden="true"></span>'
                       f'<span class="string-hz num">{self.number(hz, 1)}\u00a0{self.t.raw("unit.hz")}</span></button>')
        return "".join(out)

    def f_tunings(self):
        out = []
        for name, strings in INSTRUMENTS.items():
            cells = " ".join(f'<span style="--c:{hue(note_hz(n))}"><b>{n[0]}<sub>{n[-1]}</sub></b> {self.number(note_hz(n), 1)}</span>' for n in strings)
            out.append(f'<tr><th scope="row">{self.text("tuner.t." + name)}</th><td><div class="tuning" dir="ltr">{cells}</div></td></tr>')
        return "".join(out)

    def f_screen(self, tab):
        """A real screenshot, only when the file is there: static/screens/<language>/<tab>.webp, English as the fallback."""
        for lang in (self.lang, "en"):
            file = HERE / "static" / "screens" / lang / f"{tab}.webp"
            if file.exists():
                version = hashlib.sha256(file.read_bytes()).hexdigest()[:8]
                name = html.escape(f"{self.t.plain('nav.' + tab)}, Audio Spectrum Pro")
                return (f'<figure class="screen"><img src="/assets/screens/{lang}/{tab}.webp?v={version}" width="1320" height="2868" '
                        f'loading="lazy" decoding="async" alt="{name}"></figure>')
        return ""

    def f_screens(self):
        """The home page shows the screenshots together, in one band, when there are any."""
        found = "".join(self.f_screen(tab) for tab in ("spectrum", "levels", "room", "tuner", "generator"))
        return f'<div class="section screens"><div class="container screens-grid">{found}</div></div>' if found else ""

    def f_script_texts(self):
        t = self.t
        data = {k: t.raw(k) for k in t.english if k.startswith(SCRIPT_TEXTS)}
        return json.dumps(data, ensure_ascii=False).replace("<", "\\u003c")

    # small drawings: the state that is there before, or without, the script
    def f_tool(self, template, mode, page):
        """An instrument: a section of the home page, or the head of its own page."""
        home = mode == "home"
        lead = f"{page}.p" if home else f"{page}.lead"
        title = f"{page}.h2" if home else f"{page}.h1"
        foot = self.render("more", page=page, key=f"{page}.link") if home else ""
        return self.render(template, mode, tag="h2" if home else "h1", title=title, lead=lead,
                           extra="" if home else self.render("sub-actions"), foot=foot)

    def f_number_text(self, value):
        return self.number(float(value), 1)

    def f_dbc(self):
        return self.t.raw("unit.dba")[:-1] + "C"

    def f_short(self):
        return f'<p class="lead">{self.text("privacy.short")}</p>' if self.id == "privacy" else ""

    def f_advice_curve(self):
        """Three peaks on a smooth slope. The same formula runs in site.js, which takes the peaks away."""
        peaks = ((250, 6, 0.45), (2500, 12, 0.07), (6300, 7, 0.16))
        points = []
        for i in range(401):
            x = i / 400
            hz = 20 * 1000 ** x
            level = -14 - 26 * x - 210 * max(0, 0.1 - x) + 1.6 * math.sin(i * 0.55) * math.sin(i * 0.19) + 0.8 * math.sin(i * 1.9)
            level += sum(up * math.exp(-(math.log2(hz / f) / width) ** 2) for f, up, width in peaks)
            points.append(f"{x * 1000:.1f},{min(415, (4 - level) / 56 * 420):.1f}")
        line = " ".join(points)
        return (f'<polygon id="advice-area" points="0,420 {line} 1000,420" fill="url(#ramp-af)" opacity=".4"/>'
                f'<polyline id="advice-line" points="{line}" fill="none" stroke="url(#ramp-a)" stroke-width="2" vector-effect="non-scaling-stroke"/>')

    def f_decay_curve(self):
        points = []
        for i in range(401):
            x = i / 400
            y = 5 if x < 0.02 else 12 + (x - 0.02) / 0.98 * 270 + (6 + 10 * x) * math.sin(i * 2.399) * math.sin(i * 0.71)
            points.append(f"{x * 1000:.1f},{min(y, 298):.1f}")
        line = " ".join(points)
        return (f'<clipPath id="decay-clip"><rect id="decay-rect" width="1000" height="300"/></clipPath>'
                f'<polygon class="decay-all" points="0,300 {line} 1000,300"/><polygon class="decay-on" points="0,300 {line} 1000,300" clip-path="url(#decay-clip)"/>')

    def f_bands(self):
        times = (2.4, 2.2, 2.0, 2.0, 1.8, 1.5, 1.1)
        return "".join(f'<div style="--c:{hue(hz, "f")};--v:{v / 2.4:.3f}"><b>{self.number(v, 1)}</b><i></i><span>{hz // 1000 if hz >= 1000 else hz}{"k" if hz >= 1000 else ""}</span></div>'
                       for hz, v in zip((125, 250, 500, 1000, 2000, 4000, 8000), times))

    def f_dial(self):
        """A band from -50 to 50 cents, its middle for "in tune", and a tick for every 10 cents."""
        def at(cents, r):
            a = math.radians(cents * 0.9)
            return f"{200 + r * math.sin(a):.1f} {150 - r * math.cos(a):.1f}"

        def arc(name, cents):
            return f'<path class="{name}" d="M{at(-cents, 125)}A125 125 0 0 1 {at(cents, 125)}"/>'
        out = [arc("band", 50), arc("mid", 3)]
        out += [f'<path d="M{at(c, 106 if c % 50 else 100)}L{at(c, 112)}"/>' for c in range(-50, 51, 10) if c]
        return "".join(out)

    def f_hue(self, hz):
        return hue(float(hz))

    def f_cents(self, value):
        """Forms of the word are "one|few|many" or "one|many" in the texts; site.js picks the exact one."""
        forms, n = self.t.raw("unit.cents").split("|"), int(value)
        return f'{"\u200e\u2212" if n < 0 else ""}{abs(n)}\u00a0{forms[-2] if len(forms) > 2 else forms[-1]}'

    def f_wave(self):
        line = " ".join(f"{i * 2.5:.1f},{100 - 78 * math.sin(i * 2.5 / 1000 * 2 * math.pi * 5.4):.1f}" for i in range(401))
        return f'<polyline id="wave-line" points="{line}" fill="none" vector-effect="non-scaling-stroke"/>'

    def f_weights(self):
        def curve(kind):
            return " ".join(f"{i * 5},{(5 - weighting(20 * 1000 ** (i / 200), kind)) / 60 * 300:.1f}" for i in range(201))
        return (f'<defs><linearGradient id="ramp-w">{self.f_ramp_stops()}</linearGradient></defs>'
                f'<polyline class="weight-c" points="{curve("C")}"/><polyline class="weight-a" points="{curve("A")}" stroke="url(#ramp-w)"/>'
                f'<path id="weight-mark" d="M233 0V300"/>')

    # head
    def f_head(self):
        page, t = self.id, self.t
        if page == "notfound":
            return f'<title>{html.escape(t.plain("notfound.title"))}</title>\n<meta name="robots" content="noindex">'
        title, desc = t.plain(f"{page}.meta.title"), t.plain(f"{page}.meta.desc")
        url = DOMAIN + self.href(page)
        image = f"{DOMAIN}/assets/og/{page if page in GUIDES else 'home'}.png"
        e = html.escape
        out = [f"<title>{e(title)}</title>", f'<meta name="description" content="{e(desc)}">', f'<link rel="canonical" href="{url}">']
        if self.lang not in self.languages:
            out.append('<meta name="robots" content="noindex">')
        for lang in self.languages:
            out.append(f'<link rel="alternate" hreflang="{lang}" href="{DOMAIN}{self.href(page, lang)}">')
        out.append(f'<link rel="alternate" hreflang="x-default" href="{DOMAIN}{self.href(page, "en")}">')
        out += [f'<meta name="apple-itunes-app" content="app-id={SITE["app_id"]}">',
                '<meta property="og:type" content="website">', '<meta property="og:site_name" content="Audio Spectrum Pro">',
                f'<meta property="og:title" content="{e(title)}">', f'<meta property="og:description" content="{e(desc)}">',
                f'<meta property="og:url" content="{url}">', f'<meta property="og:image" content="{image}">',
                '<meta property="og:image:width" content="1200">', '<meta property="og:image:height" content="630">',
                f'<meta property="og:image:alt" content="{e("Audio Spectrum Pro. " + t.plain("app.what"))}">',
                f'<meta property="og:locale" content="{self.lang.replace("-", "_")}">',
                '<meta name="twitter:card" content="summary_large_image">', f'<meta name="twitter:title" content="{e(title)}">',
                f'<meta name="twitter:description" content="{e(desc)}">', f'<meta name="twitter:image" content="{image}">']
        subsets = ["latin"] + (["cyrillic"] if self.lang in ("uk", "ru") else [])
        out += [f'<link rel="preload" href="/assets/fonts/geologica-{s}.woff2" as="font" type="font/woff2" crossorigin>' for s in subsets]
        out.append(f'<script type="application/ld+json">{self.structured_data()}</script>')
        return "\n".join(out)

    def structured_data(self):
        t, page = self.t, self.id
        url = DOMAIN + self.href(page)
        app = {"@type": "MobileApplication", "@id": f"{DOMAIN}/#app", "name": "Audio Spectrum Pro", "description": t.plain("home.meta.desc"),
               "url": DOMAIN + self.href("home"), "downloadUrl": STORE, "installUrl": STORE, "sameAs": [STORE],
               "applicationCategory": "UtilitiesApplication", "operatingSystem": "iOS 16.2 or later, iPadOS 16.2 or later",
               "image": f"{DOMAIN}/assets/og/home.png", "isAccessibleForFree": True,
               "offers": {"@type": "Offer", "price": "0", "priceCurrency": "USD"},
               "featureList": [t.plain(p + ".h1") for p in GUIDES],
               "publisher": {"@type": "Organization", "name": "Croscor", "url": "https://croscor.com"}}
        graph = [app] if page in ("home", *GUIDES) else []
        graph.append({"@type": "WebPage", "@id": url, "url": url, "name": t.plain(f"{page}.meta.title"), "inLanguage": self.lang,
                      "description": t.plain(f"{page}.meta.desc"), "dateModified": SITE["updated"], "about": {"@id": f"{DOMAIN}/#app"}})
        questions = []
        for i in range(1, 20):
            if f"{page}.faq.{i}.q" not in t.english:
                break
            questions.append({"@type": "Question", "name": t.plain(f"{page}.faq.{i}.q"),
                              "acceptedAnswer": {"@type": "Answer", "text": t.plain(f"{page}.faq.{i}.a")}})
        if questions:
            graph.append({"@type": "FAQPage", "@id": url + "#faq", "inLanguage": self.lang, "mainEntity": questions})
        if page != "home":
            graph.append({"@type": "BreadcrumbList", "itemListElement": [
                {"@type": "ListItem", "position": 1, "name": "Audio Spectrum Pro", "item": DOMAIN + self.href("home")},
                {"@type": "ListItem", "position": 2, "name": t.plain(f"{page}.h1"), "item": url}]})
        return json.dumps({"@context": "https://schema.org", "@graph": graph}, ensure_ascii=False).replace("<", "\\u003c")

    def html(self):
        template = "legal" if self.id in ("privacy", "terms") else self.id
        body = self.render(template, id=self.id)
        out = self.render("base", body=body, lang=self.lang, dir="rtl" if self.rtl else "ltr", page=self.id, version=self.version,
                          analytics=SITE["analytics_id"])
        return re.sub(r"\n\s*\n+", "\n", out)


# ---- files beside the pages ----

def sitemap(languages, pages):
    out = ['<?xml version="1.0" encoding="UTF-8"?>',
           '<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9" xmlns:xhtml="http://www.w3.org/1999/xhtml">']
    for page in PAGES:
        links = "".join(f'<xhtml:link rel="alternate" hreflang="{code}" href="{DOMAIN}{pages[page, lang].href(page)}"/>'
                        for code, lang in [(l, l) for l in languages] + [("x-default", "en")])
        for lang in languages:
            out.append(f"<url><loc>{DOMAIN}{pages[page, lang].href(page)}</loc><lastmod>{SITE['updated']}</lastmod>{links}</url>")
    return "\n".join(out + ["</urlset>", ""])


def llms(t, languages):
    page = Page("home", t, languages, "")
    lines = ["# Audio Spectrum Pro", "", f"> {t.plain('home.meta.desc')}", "",
             f"- App Store: {STORE}", f"- {t.plain('store.facts')}", f"- {t.plain('honest.p1')}", f"- {t.plain('honest.p2')}", "- Publisher: Croscor", "",
             "## Instruments", ""]
    lines += [f"- [{t.plain(p + '.h1')}]({DOMAIN}{page.href(p)}): {t.plain(p + '.meta.desc')}" for p in GUIDES]
    lines += ["", "## Questions", ""]
    for p in ("home", *GUIDES):
        for i in range(1, 20):
            if f"{p}.faq.{i}.q" not in t.english:
                break
            lines += [f"### {t.plain(f'{p}.faq.{i}.q')}", "", t.plain(f"{p}.faq.{i}.a"), ""]
    lines += ["## Help and legal", ""] + [f"- [{t.plain(p + '.h1')}]({DOMAIN}{page.href(p)})" for p in LEGAL]
    lines += ["", "## Languages", "", ", ".join(LANGUAGES[l]["name"] for l in languages), ""]
    return "\n".join(lines)


def main():
    args = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    args.add_argument("--out", type=Path, default=HERE.parent / "site")
    args.add_argument("--check", action="store_true")
    args.add_argument("--preview", nargs="*", default=[], metavar="LANG")
    args = args.parse_args()
    if args.preview and args.out == HERE.parent / "site":
        sys.exit("A preview holds unfinished languages: give it its own folder with --out")

    english = json.loads((HERE / "texts/en.json").read_text("utf-8"))
    published, texts, problems = [], {}, 0
    for lang in LANGUAGES:
        if not (HERE / "texts" / f"{lang}.json").exists() and lang not in args.preview:
            continue
        t = texts[lang] = Texts(lang, None if lang == "en" else english)
        ready = t.complete >= SITE["publish_from"]
        if ready:
            published.append(lang)
        faults = t.faults()
        problems += len(t.missing) + len(t.unknown) + len(faults)
        print(f"{lang:8} {t.complete:4.0%} {'published' if ready else 'preview' if lang in args.preview else 'held back, too little is translated'}")
        for label, keys in (("missing", t.missing), ("unknown", t.unknown)):
            if keys and lang not in args.preview:
                print(f"         {label}: {', '.join(keys[:12])}{' ...' if len(keys) > 12 else ''}")
        for fault in faults:
            print(f"         {fault}")
    # What is online is in AppStore/site. A language must not disappear from there because its file is gone or fell behind.
    online = {f.parent.name for f in (HERE.parent / "site").glob("*/index.html")} - set(PAGES.values())
    lost = sorted(online - set(published))
    for lang in lost:
        print(f"{lang:8} is on the site and would disappear. To take it down on purpose, delete AppStore/site/{lang} first")
    if args.check:
        sys.exit(1 if problems or lost else 0)
    if lost and not args.preview:
        sys.exit("Nothing was built")

    # Assets. The folder is written anew each time: everything in it comes from here.
    if args.out.exists():
        shutil.rmtree(args.out)
    shutil.copytree(HERE / "static", args.out / "assets")
    css = "\n".join((HERE / "css" / f"{n}.css").read_text("utf-8") for n in ("site", "fonts"))
    js = (HERE / "js/site.js").read_text("utf-8")
    (args.out / "assets/site.css").write_text(css, "utf-8")
    (args.out / "assets/site.js").write_text(js, "utf-8")
    version = hashlib.sha256((css + js).encode()).hexdigest()[:8]

    pages = {}
    for lang, t in texts.items():
        if lang not in published and lang not in args.preview:
            continue
        for page in PAGES:
            p = pages[page, lang] = Page(page, t, published, version)
            target = args.out / p.href(page).strip("/") / "index.html"
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_text(p.html(), "utf-8")
    # The old addresses end in .html and are linked from outside.
    for page in LEGAL:
        shutil.copy(args.out / page / "index.html", args.out / f"{page}.html")
    lost = Page("home", texts["en"], published, version)
    lost.id = "notfound"
    text = lost.render("base", body=lost.render("notfound"), lang="en", dir="ltr", page="notfound", version=version, analytics=SITE["analytics_id"])
    (args.out / "404.html").write_text(text, "utf-8")
    (args.out / "sitemap.xml").write_text(sitemap(published, pages), "utf-8")
    (args.out / "robots.txt").write_text(f"User-agent: *\nAllow: /\n\nSitemap: {DOMAIN}/sitemap.xml\n", "utf-8")
    # Public by design: tells Bing and Yandex that the pages they are asked to read again are ours.
    (args.out / f"{SITE['indexnow_key']}.txt").write_text(SITE["indexnow_key"], "utf-8")
    (args.out / "llms.txt").write_text(llms(texts["en"], published), "utf-8")
    left = re.findall(r"\{\{.*?\}\}|%[a-z]+%", "".join(f.read_text("utf-8") for f in args.out.rglob("*.html")))
    if left:
        sys.exit(f"Tags left in the pages: {set(left)}")
    print(f"{len(pages)} pages in {len({l for _, l in pages})} languages, {args.out}")


if __name__ == "__main__":
    main()
