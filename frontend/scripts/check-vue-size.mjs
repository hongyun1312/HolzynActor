#!/usr/bin/env node
/*
 * 组件尺寸门禁（R6-A1，施工图 §4.1.5）。
 *
 * 规则：
 *   · 不在基线里的 .vue 文件 > 600 行 → 失败；
 *   · 在基线里的文件行数不得超过基线记录值（只减不增）→ 超过即失败；
 *   · 400 < 行数 ≤ 600 → 警告（不阻断）。
 *
 * 为什么单独做脚本而不是塞进 ESLint：ESLint 的 max-lines 规则按「全部行」计且无法
 * 表达「存量可接受、新增不许」，而本仓已经有 archunit_store 那套「冻结只减不增」的
 * 治理习惯，尺寸也沿用同一模型——基线文件就是冻结清单。
 *
 * 用法：
 *   node scripts/check-vue-size.mjs            # 门禁判定
 *   node scripts/check-vue-size.mjs --update   # 首次建基线 / 拆分后下调（拒绝上调）
 *   node scripts/check-vue-size.mjs --update --force   # 显式允许上调（必须写进提交说明）
 */
import { existsSync, readFileSync, readdirSync, writeFileSync } from 'node:fs'
import { dirname, join, relative, sep } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const FRONTEND = join(HERE, '..')
const REPO = join(FRONTEND, '..')
const BASELINE_FILE = join(FRONTEND, 'size-baseline.json')

const LIMIT = 600
const WARN = 400

/** 参与尺寸门禁的源码根（施工图 D6：debug-frontend 一并纳入）。 */
const TARGETS = [
  { dir: join(REPO, 'frontend', 'src'), label: 'frontend/src' },
  { dir: join(REPO, 'debug-frontend', 'src'), label: 'debug-frontend/src' }
]

const args = new Set(process.argv.slice(2))
const update = args.has('--update')
const force = args.has('--force')

/** 递归收集 .vue 文件。 */
function collect(dir, out = []) {
  if (!existsSync(dir)) return out
  for (const entry of readdirSync(dir, { withFileTypes: true })) {
    const full = join(dir, entry.name)
    if (entry.isDirectory()) {
      if (entry.name === 'node_modules' || entry.name === 'dist') continue
      collect(full, out)
    } else if (entry.name.endsWith('.vue')) {
      out.push(full)
    }
  }
  return out
}

/** 统一成仓库相对路径的 posix 写法，作为基线键。 */
function keyOf(file) {
  return relative(REPO, file).split(sep).join('/')
}

/** 行数 = 换行切分后的段数（含末行；与施工图 §2.2 口径一致）。 */
function lineCount(file) {
  return readFileSync(file, 'utf8').split(/\r?\n/).length
}

function loadBaseline() {
  if (!existsSync(BASELINE_FILE)) return {}
  try {
    return JSON.parse(readFileSync(BASELINE_FILE, 'utf8'))
  } catch (error) {
    console.error(`[size] 基线文件无法解析：${BASELINE_FILE}\n${error.message}`)
    process.exit(1)
  }
}

const baseline = loadBaseline()
const files = TARGETS.flatMap((t) => collect(t.dir)).map((file) => ({ file, key: keyOf(file), lines: lineCount(file) }))
files.sort((a, b) => b.lines - a.lines)

const errors = []
const warnings = []
const grown = []

for (const item of files) {
  const recorded = baseline[item.key]
  if (item.lines > LIMIT) {
    if (recorded == null) {
      errors.push(`${item.key}  ${item.lines} 行（>${LIMIT}，且不在基线内）`)
    } else if (item.lines > recorded) {
      grown.push(`${item.key}  ${recorded} → ${item.lines}`)
    }
  } else if (item.lines > WARN) {
    warnings.push(`${item.key}  ${item.lines} 行（>${WARN}）`)
  }
}

if (update) {
  const next = {}
  for (const item of files) {
    if (item.lines <= LIMIT) continue
    const recorded = baseline[item.key]
    if (recorded != null && item.lines > recorded && !force) {
      console.error(`[size] 拒绝上调基线：${item.key} ${recorded} → ${item.lines}（确需上调请加 --force 并写进提交说明）`)
      process.exit(1)
    }
    next[item.key] = item.lines
  }
  const keys = Object.keys(next).sort()
  const ordered = Object.fromEntries(keys.map((k) => [k, next[k]]))
  writeFileSync(BASELINE_FILE, `${JSON.stringify(ordered, null, 2)}\n`, 'utf8')
  console.log(`[size] 基线已更新：${keys.length} 个文件 >${LIMIT} 行进基线（${relative(REPO, BASELINE_FILE).split(sep).join('/')}）`)
  process.exit(0)
}

console.log(`[size] 扫描 ${files.length} 个 .vue（阈值 ${LIMIT} 行，警告 ${WARN} 行）`)

if (errors.length > 0) {
  console.error(`\n[size] 未登记的超标文件（${errors.length}）——禁止新增巨型组件，请拆分：`)
  for (const line of errors) console.error(`  ✗ ${line}`)
}

if (grown.length > 0) {
  console.error(`\n[size] 基线被撑大（${grown.length}）——冻结清单只减不增：`)
  for (const line of grown) console.error(`  ✗ ${line}`)
}

if (warnings.length > 0) {
  console.log(`\n[size] 警告（${warnings.length} 个文件 >${WARN} 行，不阻断）：`)
  for (const line of warnings) console.log(`  ! ${line}`)
}

const overLimit = files.filter((f) => f.lines > LIMIT).length
console.log(`\n[size] >${LIMIT} 行：${overLimit} 个（基线 ${Object.keys(baseline).length} 个）`)

if (errors.length > 0 || grown.length > 0) {
  console.error('\n[size] 未通过：先拆分，或（仅存量）在基线中登记并写明理由。')
  process.exit(1)
}

console.log('[size] 通过')
