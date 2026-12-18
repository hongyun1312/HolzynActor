/**
 * 新建世界向导的未保存草稿（同一标签页内可跨刷新恢复）。
 *
 * <p>为什么需要它：向导的前两个阶段只在前端内存里攒东西——创意发散生成的分节要等用户点
 * 「保存并继续」才落库。此时刷新页面（或误触后退再回来）会把整段生成结果丢掉，用户回来看到的是
 * 空表单，只能重花几分钟再生成一次；更糟的是项目已经建好了，画廊里躺着一个没有名字的世界。</p>
 *
 * <p>为什么放 sessionStorage 而不是 localStorage：这份草稿是「一次性编辑现场」，属于当前标签页的
 * 会话状态。存到 localStorage 会让三天后新开页面的人莫名进入别人的半成品向导。</p>
 *
 * <p>只存前端草稿字段（阶段、项目 ID、世界观分节、封面名称与简介），<b>不存任何服务端事实</b>：
 * 恢复时仍以接口读回的数据为准，草稿只补空位。</p>
 */

const STORAGE_KEY = 'holzyn:create-flow:draft'
const DRAFT_VERSION = 1

function storage() {
  try {
    return typeof window === 'undefined' ? null : window.sessionStorage
  } catch (_) {
    return null
  }
}

/**
 * 写入草稿快照（覆盖同一标签页里的上一份）。
 *
 * @param {object} state 需要恢复的字段（phase / maxPhase / projectId / pendingTaskId /
 *   preferredName / worldTitle / method / worldForm / metaForm）
 */
export function saveCreateFlowDraft(state) {
  const store = storage()
  if (!store || !state) return
  try {
    store.setItem(STORAGE_KEY, JSON.stringify({ v: DRAFT_VERSION, at: Date.now(), ...state }))
  } catch (_) {
    /* 容量/隐私模式限制：草稿是增强能力，写不进去不影响向导本身 */
  }
}

/**
 * 读取草稿快照。
 *
 * @returns {object|null} 结构合法的快照；没有/版本不符/解析失败返回 null
 */
export function readCreateFlowDraft() {
  const store = storage()
  if (!store) return null
  try {
    const raw = store.getItem(STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw)
    if (!parsed || parsed.v !== DRAFT_VERSION) return null
    return parsed
  } catch (_) {
    return null
  }
}

/** 清除草稿（世界已创建完成，或用户明确清空重来）。 */
export function clearCreateFlowDraft() {
  const store = storage()
  if (!store) return
  try {
    store.removeItem(STORAGE_KEY)
  } catch (_) {
    /* 同上：清不掉也不影响功能，下次恢复时按字段是否为空判断 */
  }
}
