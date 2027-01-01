/* The instruments of the site. No libraries. Sound from the microphone is analysed here, in the browser, and goes nowhere else. */
(() => {
  "use strict";
  const $ = (s, root = document) => root.querySelector(s);
  const $$ = (s, root = document) => [...root.querySelectorAll(s)];
  const lang = document.documentElement.lang;
  const texts = JSON.parse($("#texts").textContent);
  const calm = matchMedia("(prefers-reduced-motion: reduce)");
  const light = matchMedia("(prefers-color-scheme: light)");
  const clamp = (v, a, b) => Math.min(Math.max(v, a), b);
  const num = (v, digits = 0) => new Intl.NumberFormat(lang, { minimumFractionDigits: digits, maximumFractionDigits: digits, numberingSystem: "latn" }).format(v);

  /* ---- frequency, colour, note: the same rules as in the app ---- */
  const SPAN = Math.log(1000);
  const place = hz => Math.log(hz / 20) / SPAN;
  const hzAt = x => 20 * Math.exp(x * SPAN);
  let ramp = [], fill = [], ink = "", soft = "", paper = "";
  const rgb = hex => [1, 3, 5].map(i => parseInt(hex.slice(i, i + 2), 16));
  function readTheme() {
    const css = getComputedStyle(document.documentElement);
    /* ramp for text and thin lines, fill for large areas */
    [ramp, fill] = ["r", "f"].map(set => Array.from({ length: 10 }, (_, i) => rgb(css.getPropertyValue(`--${set}${i}`).trim())));
    ink = css.getPropertyValue("--ink"); soft = css.getPropertyValue("--third"); paper = css.getPropertyValue("--paper");
  }
  function hue(hz) {
    const p = clamp(place(hz), 0, 1) * 9, i = Math.min(Math.floor(p), 8), k = p - i;
    return `rgb(${ramp[i].map((c, n) => Math.round(c * (1 - k) + ramp[i + 1][n] * k)).join(" ")})`;
  }
  const NAMES = ["C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B"];
  function noteOf(hz) {
    const exact = 69 + 12 * Math.log2(hz / 440), midi = Math.round(exact);
    return { name: NAMES[((midi % 12) + 12) % 12], octave: Math.floor(midi / 12) - 1, cents: Math.round((exact - midi) * 100) };
  }
  const noteHTML = n => `${n.name}<sub>${n.octave}</sub>`;
  // The mark keeps the sign on the left of the number in Arabic, Hebrew and Urdu.
  const signed = c => (c > 0 ? "\u200e+" : c < 0 ? "\u200e−" : "") + num(Math.abs(c));
  /* value and unit of a frequency */
  const hzParts = hz => hz >= 9999.5 ? [num(hz / 1000, 1), texts["unit.khz"]] : hz >= 1000 ? [num(hz / 1000, 2), texts["unit.khz"]] : [num(hz, hz < 100 ? 1 : 0), texts["unit.hz"]];
  const hzText = hz => hzParts(hz).join("\u00a0");
  const plural = new Intl.PluralRules(lang);
  function centsText(c) {
    const forms = texts["unit.cents"].split("|"), rule = plural.select(Math.abs(c));
    return `${signed(c)}\u00a0${rule === "one" ? forms[0] : rule === "few" && forms.length > 2 ? forms[1] : forms[forms.length - 1]}`;
  }
  const label = (button, text) => { $("span", button).textContent = text; };

  /* ---- sound ---- */
  const audio = {
    ctx: null, out: null, page: null, mic: null, stream: null, asking: null, running: null, ringUntil: 0,
    open() {
      if (!this.ctx) {
        this.ctx = new (window.AudioContext || window.webkitAudioContext)();
        this.out = this.ctx.createGain();
        const limiter = this.ctx.createDynamicsCompressor();
        limiter.threshold.value = -6; limiter.ratio.value = 12;
        this.page = this.analyser();
        this.out.connect(limiter); limiter.connect(this.page); limiter.connect(this.ctx.destination);
      }
      if (this.ctx.state !== "running") this.ctx.resume();
      return this.ctx;
    },
    analyser() {
      const a = this.ctx.createAnalyser();
      a.fftSize = 8192; a.smoothingTimeConstant = 0; a.minDecibels = -140;
      return a;
    },
    /* On an iPhone sound of a web page follows the silent switch unless the page says that it plays. */
    session(type) { try { if (navigator.audioSession) navigator.audioSession.type = type; } catch { /* older Safari */ } },
    rang(seconds) { this.ringUntil = Math.max(this.ringUntil, performance.now() + seconds * 1000); },
    /* True when the microphone is on. The person may take long to answer: a request that hush() has called off meanwhile gives false. */
    async listen() {
      if (!navigator.mediaDevices?.getUserMedia) throw new DOMException("", "NotSupportedError");
      stopTone();
      this.session("play-and-record");
      const mine = this.asking = {};
      let stream;
      try { stream = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: false, noiseSuppression: false, autoGainControl: false } }); }
      catch (e) { if (this.asking !== mine) return false; throw e; }
      if (this.asking !== mine) { stream.getTracks().forEach(t => t.stop()); return false; }
      this.asking = null;
      this.stream = stream;
      const ctx = this.open();
      this.mic = this.analyser();
      this.source = ctx.createMediaStreamSource(this.stream);
      this.source.connect(this.mic);
      this.stream.getAudioTracks()[0].addEventListener("ended", () => setMic(false));
      return true;
    },
    hush() {
      this.stream?.getTracks().forEach(t => t.stop());
      this.source?.disconnect();
      this.stream = this.mic = this.source = this.asking = null;
      this.session("playback");
    },
    get kind() { return this.mic ? "mic" : this.running || performance.now() < this.ringUntil ? "page" : "demo"; }
  };

  /* ---- the made-up music: the same formula as in build.py ---- */
  function demoLevels(t, out) {
    const beat = t * 1.6, count = out.length, bar = Math.floor(beat / 8) % 4;
    const root = [55, 43.65, 65.41, 49][bar], third = [1.2, 1.25, 1.25, 1.25][bar];
    const since = (every, shift = 0) => ((((beat - shift) % every) + every) % every) / 1.6;
    const parts = [];
    const tone = (hz, level, n, slope) => {
      for (let h = 1; h <= n; h++) if (hz * h < 18000) parts.push([hz * h, level - slope * Math.log2(h) - (h % 2 ? 0 : 3)]);
    };
    tone(root, -7 - 9 * since(1), 9, 9);
    [4, 4 * third, 6].forEach((ratio, k) => tone(root * ratio, -13 - 5 * since(4) - 2 * k, 10, 7));
    tone(root * [8, 9.6, 12, 10.68, 16, 12, 10.68, 9.6][Math.floor(beat * 2) % 8], -12 - 14 * since(0.5), 8, 8);
    const kick = 60 * since(1), snare = 70 * since(2, 1), hat = 110 * since(0.5);
    const power = new Float64Array(count);
    const step = Math.log2(1000) / (count - 1);
    for (const [f, level] of parts) {
      const width = 0.018 + 3.2 / f, middle = Math.log2(f / 20) / step, reach = Math.ceil(4 * width / step);
      for (let i = Math.max(0, Math.floor(middle - reach)); i <= Math.min(count - 1, middle + reach); i++) {
        const d = (i - middle) * step / width;
        power[i] += 10 ** ((level - 6 * d * d) / 10);
      }
    }
    for (let i = 0; i < count; i++) {
      const x = i / (count - 1), oct = x * Math.log2(1000) + Math.log2(20);
      const p = power[i] + 10 ** ((-52 - 14 * x + 5 * Math.sin(i * 1.7) * Math.sin(i * 0.61 + t * 9)) / 10)
        + 10 ** ((-6 - kick - 22 * (oct - Math.log2(58)) ** 2) / 10)
        + 10 ** ((-24 - snare - 5 * (oct - Math.log2(3200)) ** 2) / 10)
        + 10 ** ((-28 - hat - 7 * (oct - Math.log2(9500)) ** 2) / 10);
      out[i] = clamp((10 * Math.log10(p) + 66) / 66, 0.01, 1);
    }
  }

  /* ---- one spectrum for all charts, computed once per frame ---- */
  const COUNT = 640;
  const spectrum = {
    now: new Float32Array(COUNT), peak: new Float32Array(COUNT), slow: new Float32Array(COUNT), raw: new Float32Array(COUNT),
    bins: null, top: -30, time: 2.62, last: 0, kind: "", frozen: false,
    step(stamp) {
      const dt = clamp((stamp - this.last) / 1000, 0, 0.1);
      this.last = stamp;
      if (this.frozen) return;
      const kind = audio.kind;
      if (kind !== this.kind) { this.kind = kind; this.peak.fill(0); this.slow.fill(0); this.top = -30; }
      if (kind === "demo") { if (!calm.matches) this.time += dt; demoLevels(this.time, this.raw); }
      else this.read(kind === "mic" ? audio.mic : audio.page, kind, dt);
      const still = calm.matches && kind === "demo";
      for (let i = 0; i < COUNT; i++) {
        const v = this.raw[i];
        this.now[i] = still || v > this.now[i] ? v : Math.max(v, this.now[i] - dt * 0.9);
        this.peak[i] = Math.max(this.now[i], this.peak[i] - dt * 0.12);
        this.slow[i] += (this.now[i] - this.slow[i]) * (still ? 1 : Math.min(1, dt * 3));
      }
    },
    read(analyser, kind, dt) {
      if (this.bins?.length !== analyser.frequencyBinCount) this.bins = new Float32Array(analyser.frequencyBinCount);
      analyser.getFloatFrequencyData(this.bins);
      const width = audio.ctx.sampleRate / analyser.fftSize, last = this.bins.length - 2;
      let loudest = -140;
      for (let i = 0; i < COUNT; i++) {
        const from = hzAt((i - 0.5) / (COUNT - 1)) / width, to = hzAt((i + 0.5) / (COUNT - 1)) / width;
        let v = -140;
        if (to - from < 1) {
          const c = (from + to) / 2, k = Math.min(Math.floor(c), last), f = c - k;
          v = this.bins[k] * (1 - f) + this.bins[k + 1] * f;
        } else for (let k = Math.ceil(from); k <= Math.min(to, last); k++) v = Math.max(v, this.bins[k]);
        v = Math.max(v, -140);
        loudest = Math.max(loudest, v);
        this.raw[i] = v;
      }
      /* The range follows the sound, slowly down and at once up, so that a quiet room is readable too. */
      const goal = Math.max(loudest + 6, kind === "mic" ? -62 : -50);
      this.top = goal > this.top ? goal : this.top + (goal - this.top) * Math.min(1, dt * 0.5);
      for (let i = 0; i < COUNT; i++) this.raw[i] = clamp(1 - (this.top - this.raw[i]) / 72, 0, 1);
    },
    /* strongest peaks as positions 0...1, at least a third of an octave apart */
    peaks(count, from = this.slow) {
      const found = [];
      for (let i = 2; i < COUNT - 2; i++)
        if (from[i] > 0.2 && from[i] >= from[i - 1] && from[i] > from[i + 1] && from[i] >= from[i - 2] && from[i] > from[i + 2]) {
          const a = from[i - 1], b = from[i], c = from[i + 1], bend = a - 2 * b + c;
          found.push({ x: (i + (bend ? clamp((a - c) / (2 * bend), -0.5, 0.5) : 0)) / (COUNT - 1), v: b });
        }
      found.sort((a, b) => b.v - a.v);
      const out = [];
      for (const p of found) if (out.length < count && out.every(q => Math.abs(q.x - p.x) > 0.045)) out.push(p);
      return out;
    }
  };

  class Chart {
    constructor(canvas, room = 1, seen = canvas) {
      this.canvas = canvas; this.g = canvas.getContext("2d"); this.room = room; this.visible = false; this.cursor = null;
      new ResizeObserver(() => { this.fit(); wake(); }).observe(canvas);
      new IntersectionObserver(e => { this.visible = e[e.length - 1].isIntersecting; wake(); }).observe(seen);
    }
    fit() {
      const scale = Math.min(devicePixelRatio || 1, 2);
      this.w = this.canvas.clientWidth; this.h = this.canvas.clientHeight;
      this.canvas.width = Math.round(this.w * scale); this.canvas.height = Math.round(this.h * scale);
      this.g.setTransform(scale, 0, 0, scale, 0, 0);
      this.colours();
    }
    colours() {
      [this.edge, this.fill] = [ramp, fill].map(colours => {
        const across = this.g.createLinearGradient(0, 0, this.w || 1, 0);
        colours.forEach((c, i) => across.addColorStop(i / 9, `rgb(${c.join(" ")})`));
        return across;
      });
    }
    line(values) {
      const { g, w, h } = this;
      for (let i = 0; i < COUNT; i++) {
        const x = i / (COUNT - 1) * w, y = h - values[i] * h * this.room;
        if (i) g.lineTo(x, y); else g.moveTo(x, y);
      }
    }
    draw() {
      if (!this.w) return;
      const { g, w, h } = this;
      g.clearRect(0, 0, w, h);
      g.fillStyle = this.fill; g.strokeStyle = this.edge;
      g.beginPath(); g.moveTo(0, h); this.lineOn(spectrum.now); g.lineTo(w, h); g.closePath();
      g.globalAlpha = 0.4; g.fill(); g.globalAlpha = 1;
      g.lineJoin = "bevel"; g.lineWidth = 2;
      g.beginPath(); this.line(spectrum.now); g.stroke();
      if (this.room < 1) {
        g.globalAlpha = 0.55; g.lineWidth = 1.25; g.beginPath(); this.line(spectrum.peak); g.stroke(); g.globalAlpha = 1;
      }
      if (spectrum.frozen && this.room < 1) this.names();
      if (this.cursor !== null) {
        g.fillStyle = ink; g.fillRect(this.cursor * w - 0.75, 0, 1.5, h);
      }
    }
    lineOn(values) {
      const { g, w, h } = this;
      for (let i = 0; i < COUNT; i++) g.lineTo(i / (COUNT - 1) * w, h - values[i] * h * this.room);
    }
    names() {
      const { g, w, h } = this;
      g.font = `500 ${w < 700 ? 15 : 17}px Geologica, system-ui, sans-serif`;
      const taken = [];
      for (const p of spectrum.peaks(w < 700 ? 3 : 5, spectrum.now)) {
        const hz = hzAt(p.x), n = noteOf(hz), text = `${hzText(hz)}, ${n.name}${n.octave}`, size = g.measureText(text).width;
        const x = clamp(p.x * w - size / 2, 12, w - size - 12), y = h - p.v * h * this.room;
        if (taken.some(t => x < t + size + 24 && x + size + 24 > t)) continue;
        taken.push(x);
        g.fillStyle = hue(hz); g.fillRect(p.x * w - 1, Math.max(y - 18, 26), 2, 14);
        if (light.matches) g.fillStyle = ink;
        g.fillText(text, x, Math.max(y - 26, 18));
      }
    }
  }

  readTheme();
  const charts = [];
  let raf = 0;
  const jobs = new Set();
  function frame(stamp) {
    raf = 0;
    const seen = charts.filter(c => c.visible);
    if (seen.length) { spectrum.step(stamp); seen.forEach(c => c.draw()); readLive(stamp); }
    jobs.forEach(job => { if (job(stamp) === false) jobs.delete(job); });
    const moving = !spectrum.frozen && !(calm.matches && audio.kind === "demo");
    if (jobs.size || (seen.length && moving)) wake();
  }
  function wake() { if (!raf && !document.hidden) raf = requestAnimationFrame(frame); }
  document.addEventListener("visibilitychange", () => { spectrum.last = performance.now(); wake(); });
  const run = job => { jobs.add(job); wake(); };

  /* ---- live spectrum ---- */
  const live = $("#live-canvas");
  let hero = null, reading = null, readAt = 0;
  if (live) {
    const wide = matchMedia("(min-width: 48.01rem)");
    hero = new Chart(live, wide.matches ? 0.74 : 0.86, $("#live"));
    wide.addEventListener("change", () => { hero.room = wide.matches ? 0.74 : 0.86; wake(); });
    charts.push(hero);
    live.parentElement.classList.add("is-live");
    const point = e => { hero.cursor = clamp(e.offsetX / hero.w, 0, 1); readAt = 0; wake(); if (!raf) readLive(performance.now()); };
    live.addEventListener("pointermove", point);
    live.addEventListener("pointerdown", point);
    ["pointerleave", "pointercancel"].forEach(n => live.addEventListener(n, () => { hero.cursor = null; readAt = 0; wake(); }));
    const freeze = $("#freeze");
    freeze.addEventListener("click", () => {
      spectrum.frozen = !spectrum.frozen;
      freeze.setAttribute("aria-pressed", spectrum.frozen);
      label(freeze, texts[spectrum.frozen ? "live.unfreeze" : "live.freeze"]);
      readAt = 0; wake();
    });
  }
  function readLive(stamp) {
    if (!hero || !hero.visible || stamp - readAt < 160) return;
    readAt = stamp;
    const box = $("#live-value"), pitch = $("#live-pitch");
    let state = "live.is_" + (spectrum.kind || "demo"), hz = 0;
    if (hero.cursor !== null) { hz = hzAt(hero.cursor); state = "live.is_cursor"; }
    else {
      const all = spectrum.peaks(4, spectrum.frozen ? spectrum.now : spectrum.slow);
      /* stay with the reading unless another peak is clearly stronger */
      const same = reading && !spectrum.frozen && all.find(p => Math.abs(p.x - reading) < 0.006 && all[0].v - p.v < 0.05);
      const best = same || all[0];
      reading = best ? best.x : null;
      if (best) hz = hzAt(best.x);
    }
    $("#live-state").textContent = texts[state];
    if (!hz) { box.textContent = texts["live.quiet"]; box.style.setProperty("--c", soft); pitch.textContent = ""; return; }
    const [value, unit] = hzParts(hz), n = noteOf(hz);
    box.innerHTML = `${value}<small>${unit}</small>`;
    box.style.setProperty("--c", hue(hz));
    pitch.textContent = `${n.name}${n.octave}, ${centsText(n.cents)}`;
  }

  /* ---- microphone ---- */
  const micButton = $("#mic") || $("#tuner-mic"), micNote = $("#mic-note") || $("#tuner-mic-note");
  const micText = micButton && $("span", micButton).textContent, micNoteText = micNote?.textContent;
  async function setMic(on) {
    if (on) {
      try { if (!await audio.listen()) return; micNote.textContent = micNoteText; }
      catch (e) {
        audio.hush();
        micNote.textContent = texts[e.name === "NotAllowedError" || e.name === "SecurityError" ? "live.denied" : e.name === "NotSupportedError" || e.name === "TypeError" ? "live.unsupported" : "live.nomic"];
        return;
      }
      if (spectrum.frozen) $("#freeze")?.click();
      if ($("#tuner-mic")) run(hear);
    } else audio.hush();
    micButton.setAttribute("aria-pressed", !!audio.mic);
    label(micButton, audio.mic ? texts["live.mic_off"] : micText);
    if (!audio.mic && $("#tuner-mic")) showString();
    dock(); wake();
  }
  micButton?.addEventListener("click", () => { if (!audio.asking) setMic(!audio.mic); });
  addEventListener("pagehide", () => { if (audio.mic || audio.asking) setMic(false); stopTone(); });

  /* ---- dock: what sounds now, with its spectrum and a stop button, while its own controls are out of sight ---- */
  const dockBox = $("#dock");
  const near = new Map();
  charts.push(new Chart($(".dock-chart")));
  [micButton, $("#gen-play")].filter(Boolean).forEach(b => new IntersectionObserver(e => { near.set(b, e[e.length - 1].isIntersecting); dock(); }).observe(b));
  function dock() {
    const own = audio.mic ? micButton : audio.running ? $("#gen-play") : null;
    dockBox.hidden = !own || near.get(own) !== false;
    if (own) $("#dock-text").textContent = audio.mic ? texts["dock.mic"] : `${texts["dock.playing"]}: ${toneText()}`;
  }
  $("#dock-stop").addEventListener("click", () => { if (audio.mic) setMic(false); else stopTone(); });

  /* ---- advice ---- */
  const PEAKS = { a: [250, 6, 0.45, 0], b: [2500, 12, 0.07, 0], c: [6300, 7, 0.16, 0] };
  function drawAdvice() {
    const points = [];
    for (let i = 0; i <= 400; i++) {
      const x = i / 400, hz = hzAt(x);
      let level = -14 - 26 * x - 210 * Math.max(0, 0.1 - x) + 1.6 * Math.sin(i * 0.55) * Math.sin(i * 0.19) + 0.8 * Math.sin(i * 1.9);
      for (const [f, up, width, cut] of Object.values(PEAKS)) level += up * (1 - cut) * Math.exp(-((Math.log2(hz / f) / width) ** 2));
      points.push(`${(x * 1000).toFixed(1)},${Math.min(415, (4 - level) / 56 * 420).toFixed(1)}`);
    }
    $("#advice-line").setAttribute("points", points.join(" "));
    $("#advice-area").setAttribute("points", `0,420 ${points.join(" ")} 1000,420`);
  }
  $$("[data-cut]").forEach(button => button.addEventListener("click", () => {
    const peak = PEAKS[button.dataset.cut], on = button.getAttribute("aria-pressed") !== "true", from = peak[3], start = performance.now();
    button.setAttribute("aria-pressed", on);
    run(stamp => {
      const k = calm.matches ? 1 : clamp((stamp - start) / 240, 0, 1);
      peak[3] = from + ((on ? 1 : 0) - from) * (1 - (1 - k) ** 3);
      drawAdvice();
      return k < 1;
    });
  }));

  /* ---- levels ---- */
  const level = $("#level");
  function showLevel() {
    const v = +level.value, hours = 8 * 2 ** ((85 - v) / 3);
    $("#level-value").textContent = num(v);
    $("#level-word").textContent = texts[`levels.w${clamp(Math.round(v / 10) * 10, 30, 120)}`];
    const [n, unit] = hours >= 1 ? [num(hours, hours < 10 && hours % 1 > 0.05 && hours % 1 < 0.95 ? 1 : 0), "h"] : hours * 60 >= 1 ? [num(hours * 60), "min"] : [num(hours * 3600), "s"];
    const text = hours >= 24 ? texts["levels.safe_all"] : `${n}\u00a0${texts["unit." + unit]} ${texts["levels.safe"]}`;
    $("#level-time").textContent = text;
    $("#wedge-rect").setAttribute("width", (v - 30) / 90 * 1000);
    level.setAttribute("aria-valuetext", `${num(v)} ${texts["unit.dba"]}, ${text}`);
  }
  if (level) { level.addEventListener("input", showLevel); showLevel(); }

  const weight = $("#weight");
  function weighting(hz, kind) {
    const f = hz * hz, c = 12194 ** 2 * f / ((f + 20.6 ** 2) * (f + 12194 ** 2));
    return kind === "C" ? 20 * Math.log10(c) + 0.06 : 20 * Math.log10(c * f / Math.sqrt((f + 107.7 ** 2) * (f + 737.9 ** 2))) + 2;
  }
  function showWeight() {
    const x = weight.value / 1000, hz = hzAt(x);
    $("#weight-a").textContent = num(80 + weighting(hz, "A"), 1);
    $("#weight-c").textContent = num(80 + weighting(hz, "C"), 1);
    $("#weight-mark").setAttribute("d", `M${x * 1000} 0V300`);
    weight.setAttribute("aria-valuetext", hzText(hz));
  }
  if (weight) { weight.addEventListener("input", showWeight); showWeight(); }

  /* ---- room ---- */
  const ROOMS = [
    [0.5, 0.45, 0.4, 0.4, 0.4, 0.35, 0.3], [0.8, 0.7, 0.6, 0.6, 0.6, 0.5, 0.45],
    [2.4, 2.2, 2.0, 2.0, 1.8, 1.5, 1.1], [5.2, 5.4, 5.2, 4.8, 4.1, 2.9, 1.7]
  ];
  const clap = $("#clap");
  let clapping = null;
  const stopClap = () => { try { clapping?.stop(); } catch { /* already over */ } clapping = null; };
  const roomIndex = () => +$("[name=room]:checked").value - 1;
  function showRoom() {
    const times = ROOMS[roomIndex()], rt = (times[2] + times[3]) / 2, most = Math.max(...times);
    $("#room-value").textContent = num(rt, 1);
    $("#room-verdict").textContent = texts[`room.v${roomIndex() + 1}`];
    $$("#bands div").forEach((d, i) => { d.style.setProperty("--v", times[i] / most); $("b", d).textContent = num(times[i], most < 1 ? 2 : 1); });
    const axis = $("#room-axis");
    axis.innerHTML = [0, 0.25, 0.5, 0.75, 1].map(k => `<span style="left:${k * 100}%">${num(rt * k, rt < 1 ? 2 : 1)}${k === 1 ? "\u00a0" + texts["unit.s"] : ""}</span>`).join("");
    $("#decay-rect").setAttribute("width", 1000);
  }
  /* A clap in a room: a short burst and noise that dies away at its own speed in the bass, the middle and the treble. */
  function clapSound(ctx, times) {
    const rate = ctx.sampleRate, length = Math.floor(rate * Math.min(Math.max(...times) * 0.9 + 0.1, 5));
    const buffer = ctx.createBuffer(2, length, rate);
    const drop = t => Math.exp(-6.9078 / (t * rate));
    const kLow = 1 - Math.exp(-2 * Math.PI * 350 / rate), kHigh = 1 - Math.exp(-2 * Math.PI * 3000 / rate);
    for (let side = 0; side < 2; side++) {
      const out = buffer.getChannelData(side);
      const dLow = drop(times[1]), dMid = drop(times[3]), dHigh = drop(times[5]);
      let low = 0, mid = 0, eLow = 0.22, eMid = 0.3, eHigh = 0.26;
      for (let i = 0; i < length; i++) {
        const n = Math.random() * 2 - 1;
        low += (n - low) * kLow; mid += (n - mid) * kHigh;
        out[i] = 1.6 * low * eLow + (mid - low) * eMid + (n - mid) * eHigh + (i < rate * 0.006 ? n * 0.9 * (1 - i / (rate * 0.006)) : 0);
        eLow *= dLow; eMid *= dMid; eHigh *= dHigh;
      }
    }
    return buffer;
  }
  clap?.addEventListener("click", () => {
    if (audio.mic || audio.asking) setMic(false);
    audio.session("playback");
    const ctx = audio.open(), times = ROOMS[roomIndex()], rt = (times[2] + times[3]) / 2;
    stopClap();
    const source = clapping = ctx.createBufferSource(), gain = ctx.createGain();
    source.buffer = clapSound(ctx, times); gain.gain.value = 0.7;
    source.connect(gain); gain.connect(audio.out); source.start();
    audio.rang(rt);
    const start = performance.now(), rect = $("#decay-rect");
    if (!calm.matches) run(stamp => {
      if (clapping !== source) return false;
      const k = clamp((stamp - start) / 1000 / rt, 0, 1);
      rect.setAttribute("width", k * 1000);
      return k < 1;
    });
  });
  if (clap) { $$("[name=room]").forEach(r => r.addEventListener("change", () => { stopClap(); showRoom(); })); showRoom(); }

  const calc = $("#calc");
  function showCalc() {
    const l = +calc.l.value, w = +calc.w.value, h = +calc.h.value, area = 2 * (l * w + l * h + w * h);
    ["l", "w", "h"].forEach(k => { calc[k].nextElementSibling.textContent = `${num(+calc[k].value, 1)}\u00a0${texts["unit.m"]}`; });
    $("#calc-value").textContent = num(0.161 * l * w * h / (area * +calc.a.value), 1);
  }
  if (calc) { calc.addEventListener("input", showCalc); calc.addEventListener("submit", e => e.preventDefault()); showCalc(); }

  /* ---- tuner ---- */
  const peg = $("#peg"), needle = $("#needle");
  let string = $(".string"), angle = -20.7, goal = -20.7, voice = null, speed = 0;
  const strings = () => $$(".strings:not([hidden]) .string");
  function showCents(cents, silent) {
    const word = $(".tuner-word"), ok = Math.abs(cents) <= 3;
    word.classList.toggle("is-in", !silent && ok);
    $(".ok", word).hidden = silent || !ok;
    $("#tuner-word").textContent = silent ? texts["tuner.play_something"] : texts[ok ? "tuner.in_tune" : cents < 0 ? "tuner.flat" : "tuner.sharp"];
    $("#tuner-cents").textContent = silent ? "" : centsText(cents);
    goal = silent ? -45 : clamp(cents, -50, 50) * 0.9;
    run(moveNeedle);
  }
  function moveNeedle() {
    if (calm.matches) { angle = goal; speed = 0; }
    speed = (speed + (goal - angle) * 0.09) * 0.72; angle += speed;
    needle.style.transform = `rotate(${angle.toFixed(2)}deg)`;
    return Math.abs(goal - angle) > 0.05 || Math.abs(speed) > 0.05;
  }
  function showString() {
    const hz = +string.dataset.hz, cents = +string.dataset.cents, box = $("#tuner-note");
    strings().forEach(s => s.setAttribute("aria-pressed", s === string));
    box.innerHTML = noteHTML(noteOf(hz)); box.style.setProperty("--c", hue(hz));
    peg.value = cents;
    peg.setAttribute("aria-valuetext", centsText(cents));
    showCents(cents);
  }
  /* A plucked string after Karplus and Strong. The pitch is set by the playing speed, so the peg can be turned while it sounds. */
  const plucked = new Map();
  const damp = () => { voice?.gain.gain.setTargetAtTime(0, audio.ctx.currentTime, 0.02); voice = null; };
  function pluck() {
    if (audio.mic || audio.asking) setMic(false);
    audio.session("playback");
    const ctx = audio.open(), hz = +string.dataset.hz, rate = ctx.sampleRate;
    if (!plucked.has(hz)) {
      const period = Math.round(rate / hz - 0.5), length = Math.floor(rate * 3.2), buffer = ctx.createBuffer(1, length, rate), out = buffer.getChannelData(0);
      let smooth = 0;
      const soften = clamp(0.25 + hz / 900, 0.3, 0.75);
      for (let i = 0; i < period; i++) { smooth += (Math.random() * 2 - 1 - smooth) * soften; out[i] = smooth; }
      const keep = 0.5 * Math.pow(0.001, 1 / (hz * 3.4));
      for (let i = period + 1; i < length; i++) out[i] = keep * (out[i - period] + out[i - period - 1]);
      for (let i = 0; i < rate * 0.1; i++) out[length - 1 - i] *= i / (rate * 0.1);
      plucked.set(hz, { buffer, tuned: rate / (period + 0.5) });
    }
    const { buffer, tuned } = plucked.get(hz);
    damp();
    const source = ctx.createBufferSource(), gain = ctx.createGain(), me = string, start = performance.now();
    source.buffer = buffer; gain.gain.value = 0.8;
    voice = { source, gain, base: hz / tuned };
    source.playbackRate.value = voice.base * 2 ** (+string.dataset.cents / 1200);
    source.connect(gain); gain.connect(audio.out); source.start();
    audio.rang(2.6);
    showString();
    if (calm.matches) return;
    strings().forEach(s => s.classList.toggle("is-ringing", s === me));
    run(stamp => {
      const age = (stamp - start) / 1000;
      me.style.setProperty("--amp", (5 * Math.exp(-age * 1.6)).toFixed(2));
      if (age < 3 && string === me) return true;
      me.classList.remove("is-ringing");
      return false;
    });
  }
  if (string) {
    $$(".string").forEach(s => s.addEventListener("click", () => { string = s; pluck(); }));
    peg.addEventListener("input", () => {
      string.dataset.cents = peg.value;
      if (voice) voice.source.playbackRate.value = voice.base * 2 ** (+peg.value / 1200);
      if (!audio.mic) showString();
    });
    peg.addEventListener("change", () => { if (!audio.mic && performance.now() > audio.ringUntil - 1200) pluck(); });
    $("#instrument")?.addEventListener("change", e => {
      $$(".strings").forEach(s => { s.hidden = s.dataset.strings !== e.target.value; });
      string = strings()[0]; damp(); showString();
    });
    showString();
  }
  /* Pitch of the microphone: the YIN method on every second sample, some ten times a second. */
  let heardAt = 0, heldAt = 0, wave = null;
  function hear(stamp) {
    if (!audio.mic) return false;
    if (stamp - heardAt < 90) return true;
    heardAt = stamp;
    if (!wave) { wave = new Float32Array(audio.mic.fftSize); }
    audio.mic.getFloatTimeDomainData(wave);
    const hz = pitchOf(wave, audio.ctx.sampleRate);
    if (hz) {
      const n = noteOf(hz), box = $("#tuner-note");
      heldAt = stamp;
      box.innerHTML = noteHTML(n); box.style.setProperty("--c", hue(hz));
      showCents(n.cents);
    } else if (stamp - heldAt > 2500) { showCents(0, true); }
    return true;
  }
  function pitchOf(full, rate) {
    const size = full.length >> 1, x = new Float32Array(size);
    let power = 0;
    for (let i = 0; i < size; i++) { x[i] = (full[2 * i] + full[2 * i + 1]) / 2; power += x[i] * x[i]; }
    if (Math.sqrt(power / size) < 0.0015) return 0;
    const sr = rate / 2, longest = Math.min(Math.floor(sr / 28), size >> 1), window = size - longest, d = new Float32Array(longest + 1);
    let sum = 0;
    for (let lag = 1; lag <= longest; lag++) {
      let s = 0;
      for (let i = 0; i < window; i += 2) { const e = x[i] - x[i + lag]; s += e * e; }
      sum += s; d[lag] = sum ? s * lag / sum : 1;
    }
    for (let lag = Math.max(2, Math.floor(sr / 2000)); lag < longest; lag++) {
      if (d[lag] < 0.14) {
        while (lag + 1 < longest && d[lag + 1] < d[lag]) lag++;
        const a = d[lag - 1], b = d[lag], c = d[lag + 1], bend = a - 2 * b + c;
        return sr / (lag + (bend ? (a - c) / (2 * bend) : 0));
      }
    }
    return 0;
  }

  /* ---- generator ---- */
  const gen = $("#generator"), freq = $("#gen-freq"), play = $("#gen-play"), exact = $("#gen-exact"), volume = $("#gen-volume");
  let tone = 440, player = null;
  const kindNow = () => $("[name=kind]:checked").value;
  const toneText = () => kindNow() === "tone" ? hzText(tone) : texts["gen." + kindNow()];
  const loudness = () => (volume.value / 100) ** 2 * 0.5;
  function showTone(hz, typed) {
    tone = clamp(hz, 20, 20000);
    const [value, unit] = hzParts(tone), noise = kindNow() === "pink" || kindNow() === "white";
    $("#gen-value").textContent = noise ? "20-20k" : value;
    $("#gen-unit").textContent = noise ? texts["unit.hz"] : unit;
    const n = noteOf(tone);
    $("#gen-note").innerHTML = noise ? "" : `${noteHTML(n)} ${n.cents ? centsText(n.cents) : ""}`;
    gen.style.setProperty("--c", hue(tone));
    gen.classList.toggle("is-noise", noise);
    freq.value = place(tone) * 1000;
    freq.setAttribute("aria-valuetext", `${hzText(tone)}, ${n.name}${n.octave}`);
    if (!typed) exact.value = +(tone < 1000 ? tone.toFixed(1) : tone.toFixed(0));
    if (player?.osc && kindNow() === "tone") player.osc.frequency.setTargetAtTime(tone, audio.ctx.currentTime, 0.015);
    drawWave(player ? performance.now() : 0);
    dock();
  }
  /* The wave on the screen: more turns for a higher tone, noise for noise. */
  function drawWave(stamp) {
    const noise = gen.classList.contains("is-noise"), turns = 1.2 * 1.9 ** (place(tone) * 6.2), shift = calm.matches ? 0 : stamp / 1000 * 2.4, points = [];
    const steps = turns > 25 ? 900 : 400;
    for (let i = 0; i <= steps; i++) {
      const x = i / steps;
      const y = noise ? (Math.sin(i * 12.99 + Math.floor(stamp / 70)) * 43758.5 % 1) * (kindNow() === "pink" ? 0.62 : 1) : Math.sin(2 * Math.PI * x * turns - shift);
      points.push(`${(x * 1000).toFixed(1)},${(100 - 78 * y).toFixed(1)}`);
    }
    $("#wave-line").setAttribute("points", points.join(" "));
  }
  function noiseBuffer(ctx, pink) {
    const buffer = ctx.createBuffer(1, ctx.sampleRate * 4, ctx.sampleRate), out = buffer.getChannelData(0);
    let a = 0, b = 0, c = 0;
    for (let i = 0; i < out.length; i++) {
      const n = Math.random() * 2 - 1;
      if (pink) { a = 0.99765 * a + n * 0.099046; b = 0.963 * b + n * 0.2965164; c = 0.57 * c + n * 1.0526913; out[i] = (a + b + c + n * 0.1848) * 0.16; }
      else out[i] = n * 0.5;
    }
    return buffer;
  }
  function startTone() {
    if (audio.mic || audio.asking) setMic(false);
    audio.session("playback");
    const ctx = audio.open(), gain = ctx.createGain(), kind = kindNow(), now = ctx.currentTime;
    gain.gain.value = 0; gain.gain.setTargetAtTime(loudness(), now, 0.03); gain.connect(audio.out);
    const me = { gain, start: performance.now() };
    if (kind === "tone" || kind === "sweep") {
      me.osc = me.source = ctx.createOscillator();
      me.osc.frequency.value = kind === "sweep" ? 20 : tone;
    } else { me.source = ctx.createBufferSource(); me.source.buffer = noiseBuffer(ctx, kind === "pink"); me.source.loop = true; }
    me.source.connect(gain); me.source.start();
    player = audio.running = me;
    if (spectrum.frozen) $("#freeze")?.click();
    run(stamp => {
      if (player !== me) return false;
      if (kind === "sweep") {
        const hz = hzAt((stamp - me.start) / 12000 % 1);
        me.osc.frequency.setTargetAtTime(hz, ctx.currentTime, 0.008);
        showTone(hz);
      } else drawWave(stamp);
      return true;
    });
    play.setAttribute("aria-pressed", "true"); label(play, texts["gen.stop"]);
    dock();
  }
  function stopTone() {
    if (!player) return;
    const { gain, source } = player, now = audio.ctx.currentTime;
    gain.gain.cancelScheduledValues(now); gain.gain.setTargetAtTime(0, now, 0.03); source.stop(now + 0.3);
    player = audio.running = null;
    play.setAttribute("aria-pressed", "false"); label(play, texts["gen.play"]);
    dock();
  }
  if (gen) {
    play.addEventListener("click", () => player ? stopTone() : startTone());
    /* Whoever picks a frequency wants to hear it: noise and sweep give way to the tone. */
    const toTone = () => {
      if (kindNow() === "tone") return;
      $("[name=kind][value=tone]").checked = true;
      if (player) { stopTone(); startTone(); }
    };
    freq.addEventListener("input", () => { toTone(); showTone(hzAt(freq.value / 1000)); });
    exact.addEventListener("input", () => { toTone(); if (+exact.value >= 20 && +exact.value <= 20000) showTone(+exact.value, true); });
    exact.addEventListener("change", () => showTone(+exact.value || 440));
    volume.addEventListener("input", () => player?.gain.gain.setTargetAtTime(loudness(), audio.ctx.currentTime, 0.02));
    $$("[name=kind]").forEach(k => k.addEventListener("change", () => { const on = !!player; stopTone(); showTone(tone); if (on) startTone(); }));
    $$(".set").forEach(b => b.addEventListener("click", () => {
      toTone();
      showTone(+b.dataset.hz);
      gen.scrollIntoView({ behavior: calm.matches ? "auto" : "smooth" });
    }));
    showTone(440);
  }

  /* ---- the filled part of the faders ---- */
  $$(".volume input, .calc input").forEach(fader => {
    const show = () => fader.style.setProperty("--at", (fader.value - fader.min) / (fader.max - fader.min));
    fader.addEventListener("input", show); show();
  });

  /* ---- theme changes, menu ---- */
  light.addEventListener("change", () => { readTheme(); charts.forEach(c => c.colours()); readAt = 0; if (gen) showTone(tone); if (string && !audio.mic) showString(); wake(); });
  document.addEventListener("click", e => { const menu = $(".menu[open]"); if (menu && (!menu.contains(e.target) || e.target.closest("a"))) menu.open = false; });
  document.addEventListener("keydown", e => { const menu = $(".menu[open]"); if (e.key === "Escape" && menu) { menu.open = false; $("summary", menu).focus(); } });
})();
