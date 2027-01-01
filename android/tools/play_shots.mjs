#!/usr/bin/env node
// Pictures of the Google Play listing.
//
//   node android/tools/play_shots.mjs --raw <folder> --fonts <folder> [--out <folder>] [--only uk,ar]
//   node android/tools/play_shots.mjs --graphics      android/store/graphics/icon.png and feature.png
//
// Out come <Play language>/<n>.png, 1440 x 2560. A raw picture is a plain screenshot of a phone in the dark theme:
// <raw>/<file of the table>-<language>.png, the language as its App Store code (uk, pt-BR) or its English name (ukrainian);
// English has no ending or en-US. A language without its own picture takes the English one, and the script says so.
//
// --fonts: the fonts Android itself uses, as FONTS below names them, from https://github.com/google/fonts (folder ofl/), all free.
// The computer rarely has all of them, and a script it has not would come out as empty boxes.
// Needs the package `playwright`. CHROMIUM=<file> takes a browser that is already there.
import { createRequire } from 'node:module'
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { dirname, join, resolve } from 'node:path'
import { fileURLToPath, pathToFileURL } from 'node:url'

// The row of the gallery: the caption (key in AppStore/listing/captions) and the raw picture below --raw. At most 8.
const PICTURES = [
  ['spectrum', 'spectrum/music'],
  ['advice', 'spectrum/advice'],
  ['level', 'levels/level'],
  ['room', 'room/result'],
  ['tuner', 'tuner/guitar'],
  ['generator', 'generator/tone'],
  ['loudness', 'levels/loudness'],
]

// App Store language -> font file and line height, where Roboto has no letters for it.
const FONTS = {
  'ar-SA': ['NotoSansArabic', 1.35], he: ['NotoSansHebrew', 1.15], 'ur-PK': ['NotoNastaliqUrdu', 1.9], 'bn-BD': ['NotoSansBengali', 1.25],
  'gu-IN': ['NotoSansGujarati', 1.25], hi: ['NotoSansDevanagari', 1.25], 'mr-IN': ['NotoSansDevanagari', 1.25],
  'pa-IN': ['NotoSansGurmukhi', 1.25], 'kn-IN': ['NotoSansKannada', 1.35], 'ml-IN': ['NotoSansMalayalam', 1.35],
  'ta-IN': ['NotoSansTamil', 1.25], 'te-IN': ['NotoSansTelugu', 1.4], th: ['NotoSansThai', 1.35], ja: ['NotoSansJP', 1.2],
  ko: ['NotoSansKR', 1.2], 'zh-Hans': ['NotoSansSC', 1.2], 'zh-Hant': ['NotoSansTC', 1.2],
}
const RTL = new Set(['ar-SA', 'he', 'ur-PK'])

const root = resolve(dirname(fileURLToPath(import.meta.url)), '../..')
const store = join(root, 'android/store'), captions = join(root, 'AppStore/listing/captions'), texts = join(root, 'AppStore/listing/texts')
const option = name => { const i = process.argv.indexOf(`--${name}`); return i < 0 ? undefined : process.argv[i + 1] }
const stop = message => { console.error(message); process.exit(1) }
const url = path => pathToFileURL(resolve(path)).href

async function withPage(options, work) {
  const { chromium } = createRequire(import.meta.url)('playwright')
  const browser = await chromium.launch({ executablePath: process.env.CHROMIUM || undefined })
  try {
    const page = await browser.newPage(options)
    page.on('pageerror', error => stop(`the page fails: ${error.message}`))
    return await work(page)
  } finally {
    await browser.close()
  }
}

/** The codes of Play live in play_listing.py alone. */
function playCodes() {
  const source = readFileSync(join(root, 'android/tools/play_listing.py'), 'utf8')
  const codes = source.match(/^CODES = \{([^}]*)\}/m)[1], missing = source.match(/^NOT_ON_PLAY = \{([^}]*)\}/m)[1]
  return [Object.fromEntries([...codes.matchAll(/"([^"]+)": "([^"]+)"/g)].map(([, from, to]) => [from, to])),
    new Set([...missing.matchAll(/"([^"]+)"/g)].map(([, code]) => code))]
}

const inEnglish = (folder, name) => [`${name}.png`, `${name}-en-US.png`].map(file => join(folder, file)).find(existsSync)

function rawPicture(folder, name, language) {
  const english = new Intl.DisplayNames(['en'], { type: 'language' }).of(language).toLowerCase().replace(/[^a-z]+/g, '-').replace(/-$/, '')
  const short = new Intl.DisplayNames(['en'], { type: 'language' }).of(language.split('-')[0]).toLowerCase()
  const own = [language, english, short].map(ending => join(folder, `${name}-${ending}.png`)).find(existsSync)
  return own ? [own, true] : [inEnglish(folder, name), language.startsWith('en')]
}

async function screenshots() {
  const raw = option('raw'), fonts = option('fonts'), out = option('out') ?? join(store, 'out'), only = option('only')?.split(',')
  if (!raw || !fonts) stop('needs --raw <folder> and --fonts <folder>')
  const [codes, missing] = playCodes()
  const all = readdirSync(texts).map(file => file.replace('.json', '')).filter(language => !missing.has(language))
  const languages = all.filter(language => !only || only.includes(language) || only.includes(codes[language]))
  if (!languages.length) stop('no such language')
  const present = PICTURES.map((row, index) => [...row, index]).filter(([, name]) => inEnglish(raw, name))
  for (const [, name] of PICTURES) if (!present.some(row => row[1] === name)) console.log(`no raw picture ${name}.png, its place stays empty`)
  if (!present.length) stop('no raw pictures at all')
  const borrowed = new Set(), faults = []

  await withPage({ viewport: { width: 1080, height: 1920 }, deviceScaleFactor: 4 / 3 }, async page => {
    await page.goto(url(join(store, 'screenshots.html')))
    const loaded = new Set()
    const load = async font => {
      if (loaded.has(font)) return
      const file = join(fonts, `${font}.ttf`)
      if (!existsSync(file)) stop(`no font ${font}.ttf in --fonts`)
      await page.addStyleTag({ content: `@font-face { font-family: ${font}; src: url(${url(file)}); font-weight: 100 900 }` })
      loaded.add(font)
    }
    await load('Roboto')
    for (const language of languages) {
      const own = join(captions, `${language}.json`)
      const words = JSON.parse(readFileSync(existsSync(own) ? own : join(captions, 'en-US.json'), 'utf8'))
      const [font, lineHeight] = FONTS[language] ?? ['Roboto', 1.15], folder = join(out, codes[language] ?? language)
      await load(font)
      mkdirSync(folder, { recursive: true })
      for (const [caption, name, index] of present) {
        const [picture, isOwn] = rawPicture(raw, name, language)
        if (!isOwn) borrowed.add(language)
        const size = await page.evaluate(job => window.draw(job), {
          title: words[caption], picture: url(picture), index, count: PICTURES.length, rtl: RTL.has(language), language,
          family: font === 'Roboto' ? 'Roboto' : `${font}, Roboto`, lineHeight,
        })
        if (!size) { faults.push(`${language}/${caption}: the caption does not fit in two lines`); continue }
        await page.screenshot({ path: join(folder, `${index + 1}.png`) })
      }
    }
  })
  console.log(`${languages.length} languages, ${present.length} pictures each`)
  if (borrowed.size) console.log(`English picture taken for: ${[...borrowed].join(' ')}`)
  if (faults.length) stop(faults.join('\n'))
}

async function graphics() {
  const folder = join(store, 'graphics')
  await withPage({ viewport: { width: 1024, height: 500 } }, async page => {
    await page.goto(url(join(folder, 'feature.html')))
    await page.waitForFunction(() => document.title === 'drawn')
    await page.screenshot({ path: join(folder, 'feature.png') })
    // A canvas writes PNG with alpha, 32 bit, as Play wants the icon. Play itself rounds the corners.
    const icon = readFileSync(join(root, 'AudioSpectrumPro/Assets.xcassets/AppIcon.appiconset/AppIcon.png')).toString('base64')
    const small = await page.evaluate(async source => {
      const image = new Image(); image.src = `data:image/png;base64,${source}`; await image.decode()
      const canvas = Object.assign(document.createElement('canvas'), { width: 512, height: 512 }), context = canvas.getContext('2d')
      context.imageSmoothingQuality = 'high'; context.drawImage(image, 0, 0, 512, 512)
      return canvas.toDataURL('image/png').split(',')[1]
    }, icon)
    writeFileSync(join(folder, 'icon.png'), Buffer.from(small, 'base64'))
  })
  console.log('icon.png and feature.png')
}

await (process.argv.includes('--graphics') ? graphics() : screenshots())
