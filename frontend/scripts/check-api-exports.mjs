#!/usr/bin/env node
/*
 * API 封装唯一性门禁。
 *
 * 规则：`frontend/src/shared/api/*.js` 中，同一个导出名只能在一个模块里定义。
 *
 * 为什么：本项目按「域」拆 api 模块，同一个名字出现在两个模块意味着调用方可能从错的模块
 * 取到另一个端点的封装。2026-12 实测过一次：`fetchAiCalls` 在 dev.js 与 misc.js 各有一份，
 * 但一个显式传 10 个筛选参数、另一个传 `{ params }`；`fetchUsageStats` 更是两个完全不同的
 * 端点（按天聚合调试调用量 vs 按项目/场景/模型聚合）。名字相同、语义不同，只能靠改名解决。
 *
 * 用法：
 *   node scripts/check-api-exports.mjs
 */
import { existsSync, readFileSync, readdirSync } from 'node:fs'
import { dirname, join, relative } from 'node:path'
import { fileURLToPath } from 'node:url'

const HERE = dirname(fileURLToPath(import.meta.url))
const FRONTEND = join(HERE, '..')
const REPO = join(FRONTEND, '..')
const API_DIR = join(FRONTEND, 'src', 'shared', 'api')

const DEFINITION = /export\s+(?:const|function|async function)\s+(\w+)/g

const owners = new Map()
if (existsSync(API_DIR)) {
  for (const file of readdirSync(API_DIR)) {
    if (!file.endsWith('.js') || file === 'index.js') continue
    const source = readFileSync(join(API_DIR, file), 'utf8')
    for (const match of source.matchAll(DEFINITION)) {
      const name = match[1]
      if (!owners.has(name)) owners.set(name, new Set())
      owners.get(name).add(file)
    }
  }
}

const collisions = [...owners.entries()].filter(([, files]) => files.size > 1)

if (collisions.length) {
  for (const [name, files] of collisions) {
    console.error(`FAIL  ${name} 定义于 ${[...files].join(', ')}`)
  }
  console.error(
    `\n[API 唯一性] ${collisions.length} 个导出名重复。` +
      '\n修法：保留真实实现所在模块，其余调用方改为从该模块导入；' +
      '\n若两个封装确实是不同端点，请改名（如加 Debug 前缀）而不是并存。'
  )
  process.exit(1)
}

console.log(`[API 唯一性] 通过：${owners.size} 个导出名各只有一个定义（${relative(REPO, API_DIR).replace(/\\/g, '/')}）。`)
