                           
                
              
               
                 
 
                                                  
const number = String.raw`\d{1,9}(?:\.\d{1,3})?`
const unit = String.raw`(?:hours?|hrs?|hr|h|घंटे|घंटा|minutes?|mins?|min|m|मिनट|seconds?|secs?|sec|s|सेकंड|सेकेंड)`
const clock = String.raw`\d+(?::\d+){1,2}(?:\.\d+)?`
const time = `(?:${clock}|(?:${number}\\s*${unit}\\s*){1,3}|${number})`
const connector = String.raw`(?:[-–—−→]+|\bto\b|\bthrough\b|\buntil\b|से)`
const cue =
  /\b(?:clip(?:s)?|trim|range|timestamp|timecode|timing|from|start|end|first|last|duration)\b|क्लिप|ट्रिम|शुरू|अंत|आखिरी|पहले/i
const check = (raw        )           => ({
  review: raw.trim().slice(0, 160) || 'Check clip timing'
})

function seconds(raw        ) {
  const value = raw.trim()
  if (value.includes(':')) {
    const parts = value.split(':').map(Number)
    if (parts.slice(1).some((n) => n >= 60)) return NaN
    return parts.reduce((sum, n) => sum * 60 + n, 0)
  }
  if (/^[\d.]+$/.test(value)) return Number(value)
  let result = 0
  for (const m of value.matchAll(new RegExp(`(${number})\\s*(${unit})`, 'gi'))) {
    result += Number(m[1]) * (/^(h|घ)/i.test(m[2]) ? 3600 : /^(m|म)/i.test(m[2]) ? 60 : 1)
  }
  return result
}
const valid = (v        ) => Number.isFinite(v) && v >= 0 && v <= Number.MAX_SAFE_INTEGER / 1000
function timings(raw        )             {
  const text = raw
    .replace(/\b(?:19|20)\d{2}\s*[-–—]\s*(?:19|20)\d{2}\b/g, ' ')
    .normalize('NFKC')
    .replace(/[०-९]/g, (c) => String(c.charCodeAt(0) - 0x966))
  if (/\b(?:start|end|duration)\s*[:=]\s*(?!\d)\S/i.test(text.replace(/([:=])\s+/g, '$1')))
    return [check(raw)]
  const ranges             = []
  const pair = new RegExp(`(?<![\\w.:+-])(${time})\\s*${connector}\\s*(${time})(?![\\w.:])`, 'gi')
  let remainder = text
  for (const m of text.matchAll(pair)) {
    if (
      !/[:a-z\u0900-\u097f]/i.test(m[1] + m[2]) &&
      !/(?:clips?|trim|range|क्लिप|ट्रिम)\s*[:=(\[]?\s*$/i.test(text.slice(0, m.index)) &&
      !/^\s*(?:[,;|]|$)/.test(text.slice(m.index  + m[0].length))
    )
      continue
    if (!/[:a-z\u0900-\u097f]/i.test(m[1] + m[2]) && !cue.test(text)) continue
    const start = seconds(m[1]),
      end = seconds(m[2])
    ranges.push(valid(start) && valid(end) && end > start ? { start, end } : check(raw))
    remainder = remainder.replace(m[0], ' ')
  }
  if (ranges.length)
    return /(?:[-–→]|\bto\b)\s*\d|\d+:\d+|(?:start|end|duration)\s*[:=]\s*\d/i.test(remainder)
      ? [check(raw)]
      : ranges
  function labeled(label        ) {
    const hits = [
      ...text.matchAll(
        new RegExp(`(?:${label})\\s*(?:time\\s*)?[:=]?\\s*(${time})(?![\\w.:])`, 'gi')
      )
    ]
    return hits.length > 1 ? NaN : hits.length ? seconds(hits[0][1]) : undefined
  }
  const start = labeled('\\bstart(?:ing)?(?: at)?\\b|\\bfrom\\b|शुरुआत|शुरू')
  let end = labeled('\\bend(?: at)?\\b|\\buntil\\b|अंत')
  const duration = labeled('\\bduration\\b|अवधि'),
    first = labeled('\\bfirst\\b|पहले'),
    last = labeled('\\blast\\b|आखिरी|अंतिम')
  if ([start, end, duration, first, last].some((v) => v !== undefined)) {
    if ([start, end, duration, first, last].some((v) => v !== undefined && !valid(v)))
      return [check(raw)]
    if (last !== undefined)
      return last > 0 && [start, end, duration, first].every((v) => v === undefined)
        ? [{ last }]
        : [check(raw)]
    if (first !== undefined && [start, end, duration].some((v) => v !== undefined))
      return [check(raw)]
    if (duration !== undefined && end !== undefined) return [check(raw)]
    end = end ?? first ?? (duration !== undefined ? (start ?? 0) + duration : undefined)
    return end !== undefined && end <= (start ?? 0) ? [check(raw)] : [{ start: start ?? 0, end }]
  }
  return /(?:\b(?:from|until|start|end|duration)\s*[:=]|\d+\s*(?:seconds?|secs?|सेकंड)\s*(?:से|to)\s*$)/i.test(
    text
  ) ||
    /\d+:\d+/.test(text) ||
    /(?:trim|clips?|timing|ट्रिम|क्लिप)\s*[:=]\s*[^\s]/i.test(text)
    ? [check(raw)]
    : []
}

function urlTiming(url     )                       {
  const fragment = new URLSearchParams(url.hash.slice(1))
  const player =
    /(^|\.)(?:youtu\.be|youtube\.com|youtube-nocookie\.com|vimeo\.com|twitch\.tv|dailymotion\.com)$/i.test(
      url.hostname
    )
  if (!player && !fragment.has('t')) return

  const a =
    (player ? (url.searchParams.get('start') ?? url.searchParams.get('t')) : null) ??
    fragment.get('t')
  const b = (player ? url.searchParams.get('end') : null) ?? fragment.get('end')
  if (a === null && b === null) return
  const read = (v        ) => (new RegExp(`^(?:${time})$`, 'i').test(v.trim()) ? seconds(v) : NaN)
  const [lo, hi, ...extra] = (a ?? '0').split(',')
  const start = read(lo),
    end = b !== null ? read(b) : hi !== undefined ? read(hi) : undefined
  return !extra.length && valid(start) && (end === undefined || (valid(end) && end > start))
    ? { start, end }
    : check(a ?? b ?? '')
}

function parseClipPaste(input        ) {
  const entries               = [],
    invalid           = []
  // Unescape Markdown punctuation without decoding signed URLs or changing query order.
  const text = input.replace(/\\([.:/()[\]_-])/g, '$1').replace(/\\[ \t]*(?=\r?$)/gm, '')
  const urlPattern = /https?:\/\/[^\s<>"\x60]+/gi
  function group(lines          ) {
    const rows = lines.map((line) => {
      const urls           = []
      const note = line.replace(urlPattern, (raw) => {
        let value = raw.replace(/[.,;!\]]+$/g, '')
        while (
          value.endsWith(')') &&
          (value.match(/\)/g)?.length ?? 0) > (value.match(/\(/g)?.length ?? 0)
        )
          value = value.slice(0, -1)
        try {
          const u = new URL(value)
          if (u.username || u.password) throw Error()
          urls.push(u.href)
        } catch {
          invalid.push(value)
        }
        return ' '
      })
      return { urls, note }
    })
    const index = rows.flatMap((r, i) => (r.urls.length ? [i] : []))
    if (!index.length) {
      invalid.push(lines.join(' ').slice(0, 200))
      return
    }
    const notes = new Map                  (),
      uncertain = new Set        ()
    let next = 0
    for (let i = 0; i < rows.length; i++) {
      if (rows[i].urls.length) {
        next++
        continue
      }
      if (!rows[i].note.trim()) continue
      if (!timings(rows[i].note).length && !cue.test(rows[i].note) && index.length > 1) {
        invalid.push(rows[i].note.slice(0, 200))
        continue
      }
      const left = index[next - 1],
        right = index[next]
      if (left !== undefined && right !== undefined) {
        if (timings(rows[i].note).length) {
          uncertain.add(left)
          uncertain.add(right)
        }
        continue
      }
      const owner = left ?? right
      const list = notes.get(owner) ?? []
      list.push(rows[i].note)
      notes.set(owner, list)
    }
    for (const i of index) {
      const row = rows[i],
        annotation = [...(notes.get(i) ?? []), row.note].join(' ')
      let hints = timings(annotation)
      if (uncertain.has(i) || (row.urls.length > 1 && hints.length)) hints = [check(annotation)]
      for (const url of row.urls) {
        if (hints.length) for (const hint of hints) entries.push({ url, hint })
        else entries.push({ url, hint: urlTiming(new URL(url)) })
      }
    }
  }
  let lines           = []
  let numberedBlock = false
  for (const line of text.split(/\r?\n/)) {
    const numbered = /^\s*\d{1,5}[.)]\s+/.test(line)
    if (numbered || (!line.trim() && !numberedBlock)) {
      if (lines.length) group(lines)
      lines = []
    }
    if (numbered) numberedBlock = true
    if (line.trim()) lines.push(numbered ? line.replace(/^\s*\d{1,5}[.)]\s+/, '') : line)
  }
  if (lines.length) group(lines)
  return { entries, invalid }
}
