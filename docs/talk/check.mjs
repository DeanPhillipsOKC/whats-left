// Walks every path of a talk, for every truth and every background. Run: node check.mjs mara.json
import { readFileSync } from 'node:fs'
const talk = JSON.parse(readFileSync(process.argv[2], 'utf8')), truths = Object.keys(talk.truths)
const labels = [null, ...new Set(Object.values(talk.steps).flatMap(s => s.replies.map(r => r.needs)).filter(Boolean))]
const problems = new Set, reached = new Map, visited = new Set
let paths = 0, longest = 0, shortest = 99
const fits = (w, g) => !w || (!w.truth || w.truth === g.truth) && [].concat(w.has ?? []).every(x => g.set.has(x)) && [].concat(w.not ?? []).every(x => !g.set.has(x)) && g.trust >= (w.trust ?? -99) && g.trust < (w.trustUnder ?? 99)
const text = (v, g, at) => { const t = typeof v === 'object' ? v[g.truth] : v; if (!t) problems.add(`${at}: no text for ${g.truth}`); return t }
function walk(id, g, way) {
  if (way.length > 14) return problems.add(`too long or a loop: ${way.join(' > ')}`)
  if (id === 'END') {
    paths++; longest = Math.max(longest, way.length); shortest = Math.min(shortest, way.length)
    const end = talk.endings.find(e => fits(e.when, g))
    if (!end) return problems.add(`no ending: ${g.truth}, ${way.join(' > ')}`)
    return reached.set(end.id, (reached.get(end.id) ?? 0) + 1)
  }
  const step = talk.steps[id]
  if (!step) return problems.add(`${way.at(-1)} leads to ${id}, which is not there`)
  visited.add(id)
  const lines = step.lines.filter(l => fits(l.when, g))
  if (!lines.length) problems.add(`${id}: nothing to read`)
  lines.forEach(l => text(l.say ?? l.tell, g, id))
  const next = { ...g, set: new Set([...g.set, ...(step.set ?? [])]) }
  const open = step.replies.filter(r => fits(r.when, next) && (!r.needs || r.needs === g.label))
  if (open.length < 2) problems.add(`${id}: fewer than two replies (${g.truth}, ${g.label ?? 'no label'})`)
  if (new Set(open.map(r => r.text)).size < open.length) problems.add(`${id}: the same reply twice`)
  for (const r of open) walk(r.to, { ...next, trust: next.trust + (r.trust ?? 0), set: new Set([...next.set, ...(r.set ?? [])]) }, [...way, id])
}
for (const truth of truths) for (const label of labels) walk(talk.start, { truth, label, trust: 0, set: new Set }, [])
for (const id of Object.keys(talk.steps)) if (!visited.has(id)) problems.add(`${id} is never reached`)
for (const e of talk.endings) if (!reached.has(e.id)) problems.add(`the ending ${e.id} is never reached`)
for (const s of Object.values(talk.steps)) for (const v of [s.face, ...s.lines.flatMap(l => [l.say, l.tell])]) if (v && typeof v === 'object') for (const t of truths) if (!v[t]) problems.add(`a text is missing for ${t}`)
console.log(`${paths} paths of ${shortest} to ${longest} steps, ${reached.size} of ${talk.endings.length} endings`)
console.log([...reached].map(([k, n]) => `  ${k}: ${n}`).join('\n'))
if (problems.size) { console.log([...problems].join('\n')); process.exit(1) } else console.log('Nothing is broken.')
