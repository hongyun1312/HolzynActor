#!/usr/bin/env node
/*
 * 双前端同源镜像门禁。
 *
 * 规则：在 `debug-frontend/src` 里出现与 `frontend/src` 同名、且去注释后相似度达到阈值的
 * 文件 → 失败。这类文件即是「一个事实、两处实现」：两边各自维护，漂移只在运行时暴露。
 *
 * 为什么按「同名 + 相似度」而不是按目录：镜像历来就是靠复制同名文件产生的（personaEditor.js
 * 曾两侧 100% 相同、档案面板已漂到 42.9%）。纯逻辑应当走别名共享
 * （debug-frontend/vite.config.js 的 @persona / @shared），确实需要各自维护的外壳登记在
 * ALLOWLIST 里并写明理由。
 *
 * 用法：
 *   node scripts/check-mirror-drift.mjs
 *   node scripts/check-mirror-drift.mjs --list   # 只打印相似度，不做判定
 */
import { existsSync, readFileSync, readdirSync } from 'node:fs'
import { basename, dirname, join, relative } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const FRONTEND = join(HERE, '..')
const REPO = join(FRONTEND, '..')

const THRESHOLD = 0.95
const EXTENSIONS = new Set(['.js', '.vue'])

/** 允许两侧各自维护的外壳：只放「确实是不同 UI」的组件，不放逻辑模块。 */
const ALLOWLIST = new Map([
  [
    'debug-frontend/src/components/PersonaEditorDialog.vue',
    '外壳不同（调试台用 el-empty、主前端用 EmptyState），表单模型已由 @persona 共享'
  ]
])

const args = new Set(process.argv.slice(2))
const listOnly = args.has('--list')

function collect(dir, out = []) {
  if (!existsSync(dir)) return out
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name)
    if (entry.isDirectory()) {
      if (entry.name === 'node_modules' || entry.name === 'dist' || entry.name === 'assets') continue
      collect(full, out)
    } else if (EXTENSIONS.has(entry.name.slice(entry.name.lastIndexOf('.')))) {
      out.push(full)
    }
  }
  return out
}

/** 去注释、压空白、去空行，只留可执行/结构行。 */
function normalize(source) {
  return source
    .replace(/\/\*[\s\S]*?\*\//g, '')
    .replace(/<!--[\s\S]*?-->/g, '')
    .split(/\r?\n/)
    .map((line) => line.replace(/\s+/g, ' ').trim())
    .filter((line) => line && !line.startsWith('//') && !line.startsWith('*'))
}

/** 相似度 = 2 × 多重集交集 / 总行数（对顺序不敏感，适合判断「同一份逻辑」）。 */
function similarity(a, b) {
  const bag = new Map()
  for (const line of b) bag.set(line, (bag.get(line) || 0) + 1)
  let same = 0
  for (const line of a) {
    const count = bag.get(line) || 0
    if (count > 0) {
      same += 1
      bag.set(line, count - 1)
    }
  }
  return (2 * same) / (a.length + b.length)
}

const mainIndex = new Map()
for (const file of collect(join(REPO, 'frontend', 'src'))) {
  mainIndex.set(basename(file), file)
}

const rows = []
for (const file of collect(join(REPO, 'debug-frontend', 'src'))) {
  const twin = mainIndex.get(basename(file))
  if (!twin) continue
  const a = normalize(readFileSync(twin, 'utf8'))
  const b = normalize(readFileSync(file, 'utf8'))
  if (!a.length || !b.length) continue
  const score = similarity(a, b)
  if (score >= THRESHOLD) {
    rows.push({ file: relative(REPO, file).replace(/\\/g, '/'), twin: relative(REPO, twin).replace(/\\/g, '/'), score })
  }
}

rows.sort((x, y) => y.score - x.score)

if (listOnly) {
  for (const row of rows) {
    console.log(`${(row.score * 100).toFixed(1)}%  ${row.file}  <->  ${row.twin}`)
  }
  console.log(`>= ${THRESHOLD * 100}% 的同名文件：${rows.length} 个`)
  process.exit(0)
}

const violations = rows.filter((row) => !ALLOWLIST.has(row.file))
for (const row of rows) {
  const allowed = ALLOWLIST.has(row.file)
  const mark = allowed ? 'ALLOW' : 'FAIL '
  console.log(`${mark} ${(row.score * 100).toFixed(1)}%  ${row.file}  <->  ${row.twin}`)
}

if (violations.length) {
  console.error(
    `\n[同源镜像] ${violations.length} 个文件与主前端同源（>= ${THRESHOLD * 100}%）。` +
      '\n修法：把逻辑提到主前端模块，用 debug-frontend/vite.config.js 的 @persona / @shared 别名引用；' +
      '\n确有不同 UI 的外壳请登记到 ALLOWLIST 并写明理由。'
  )
  process.exit(1)
}

console.log(`\n[同源镜像] 通过：${rows.length} 个同源文件均在允许范围内。`)
