/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.shared.port;

import com.holzyn.actor.shared.dto.platform.PromptVars;
import com.holzyn.actor.shared.contract.FrozenApi;

/**
 * 提示词目录契约（P15；{@code PromptTemplateService} 的调用面， 落地）。
 *
 * <p><b>为什么参数是 {@code userId + projectId + code}</b>：模板有「用户级覆盖 + 项目级覆盖 + 内置默认」
 * 三层回退，回退链本身就是这个服务的核心语义。只收 {@code code} 会逼迫每个调用方自己决定「取哪一层」，
 * 于是同一套回退在 11 个模块里各写一份。</p>
 *
 * <p><b>为什么变量用 {@link PromptVars} 而不是 {@code Map}</b>：契约签名禁则（V1.2.0 §5.2）不许
 * {@code Map} 出现在签名里。{@code PromptVars} 是<b>有序</b>键值对序列——顺序还能让「同一个模板、
 * 同一批变量」在日志里可复现；{@code HashMap} 的迭代序不是承诺。</p>
 *
 * <p><b>为什么模板编码常量挂在本契约上</b>：搬到插件里的服务不能再 import legacy 的
 * {@code PromptTemplateService.CODE_*}。常量是契约的一部分（它们是模板的业务标识，不是实现细节），
 * 留一份在这里，两边就不会各自漂移。</p>
 */
@FrozenApi(since = "1.2.0", owner = "platform", status = FrozenApi.Status.DRAFT,
        note = "P15；只覆盖记忆侧真实用到的 5 个编码，其余编码等真实调用方迁移时再逐个加")
public interface PromptCatalog {

    /** 核心记忆自编辑模板（L3 核心块 update/create/delete）。 */
    String CODE_CORE_MEMORY_UPDATE = "core_memory_update";

    /** L1 记忆模糊化模板。 */
    String CODE_MEMORY_FUZZ = "memory_fuzz";

    /** L1 琐事睡眠合并模板。 */
    String CODE_MEMORY_SLEEP_MERGE = "memory_sleep_merge";

    /** 跨层记忆蒸馏模板。 */
    String CODE_MEMORY_DISTILL = "memory_distill";

    /** 记忆注入档位判定模板。 */
    String CODE_MEMORY_TIER = "memory_tier";

    // ==================== 世界生成（6 维 + 角色 + 故事规划） ====================
    // 编码是「模板目录的主键」，属于 platform 的目录语义而不是 worldgen 的私有常量：
    // 换实现（文件 → 数据库 → 远端）时键不能变，否则用户已保存的模板全部失效。

    /** 世界观维度一：核心法则。 */
    String CODE_WORLDGEN_CORELAWS = "worldgen_corelaws";

    /** 世界观维度一（日常版）：核心法则。 */
    String CODE_WORLDGEN_CORELAWS_DAILY = "worldgen_corelaws_daily";

    /** 世界观维度二：时空地理。 */
    String CODE_WORLDGEN_SPACETIME = "worldgen_spacetime";

    /** 世界观维度三（正常版）：社会权力。 */
    String CODE_WORLDGEN_SOCIETY = "worldgen_society";

    /** 世界观维度三（日常版）：人际与营生。 */
    String CODE_WORLDGEN_DAILYLIFE = "worldgen_dailylife";

    /** 世界观维度四：历史文化。 */
    String CODE_WORLDGEN_HISTORYCULTURE = "worldgen_historyculture";

    /** 世界观维度四（日常版）：历史文化。 */
    String CODE_WORLDGEN_HISTORYCULTURE_DAILY = "worldgen_historyculture_daily";

    /** 世界观维度五：存在基础。 */
    String CODE_WORLDGEN_EXISTENCE = "worldgen_existence";

    /** 世界观维度五（日常版）：存在基础。 */
    String CODE_WORLDGEN_EXISTENCE_DAILY = "worldgen_existence_daily";

    /** 世界观维度六：信息传播。 */
    String CODE_WORLDGEN_INFORMATION = "worldgen_information";

    /** 角色工作流：阵容设计。 */
    String CODE_WORLDGEN_CHARACTER_ROSTER = "worldgen_character_roster";

    /** 角色工作流：逐角色深度档案。 */
    String CODE_WORLDGEN_CHARACTER_DEPTH = "worldgen_character_depth";

    /** 角色工作流：核心角色关系网。 */
    String CODE_WORLDGEN_RELATION_WEB = "worldgen_relation_web";

    /** 故事工作流：故事宏观规划（三层力学引擎·世界版）。 */
    String CODE_WORLDGEN_STORY_PLAN = "worldgen_story_plan";

    /** 故事工作流：风格档案（世界风格宪法）。 */
    String CODE_WORLDGEN_STYLE_PROFILE = "worldgen_style_profile";

    // ==================== 世界运行（world 的 8 个场景码） ====================
    // 与上面两段同源：编码是模板目录的主键，迁移期先收录「已有跨模块消费方」的码，
    // 其余码随各自模块收口时再迁入（避免一次搬 101 个常量导致调用点大面积改名）。

    /** 世界每日帧（当日世界状态 + 事件）。 */
    String CODE_WORLD_FRAME_DAILY = "world_frame_daily";

    /** 信息失真（传闻在传播中变形）。 */
    String CODE_INFO_DISTORTION = "info_distortion";

    /** 环境描写润色（时段 × 天气）。 */
    String CODE_ENVIRONMENT_DESC = "environment_desc";

    /** 编年史蒸馏（周期性把事件压成编年史要点）。 */
    String CODE_CHRONICLE_DISTILL = "chronicle_distill";

    /** 实体状态更新（世界实体的事实状态）。 */
    String CODE_ENTITY_STATE_UPDATE = "entity_state_update";

    /** 中观指令（组织/势力向成员下发指令）。 */
    String CODE_MESO_DIRECTIVE = "meso_directive";

    /** 宏观涌现（指标越界 → 涌现事件）。 */
    String CODE_MACRO_EMERGENCE = "macro_emergence";

    /** 宏观事件叙事。 */
    String CODE_MACRO_EVENT = "macro_event";

    /** 宏观冲击（大事件对指标的冲击描述）。 */
    String CODE_MACRO_IMPACT = "macro_impact";

    /** 世界常识摘要（当前世界「人人都知道」的一段话）。 */
    String CODE_WORLD_COMMON_KNOWLEDGE = "world_common_knowledge";

    /** 场景生成（地点 AI 自动填充）。 */
    String CODE_SCENE_GENERATE = "scene_generate";

    /** 世界事件生成（时间线「AI 从世界观识别事件」；补登记——世界侧改用本端口后不再直连模板服务）。 */
    String CODE_WORLD_EVENT = "world_event";

    // ==================== 项目 / 世界初始化（project 的 7 个场景码） ====================
    // 与上同源：编码是模板目录主键。这 7 个码原先由 project 直连 PromptTemplateService 的静态常量，
    // 迁出后必须由目录侧持有；否则「换模板实现」时 project 里的字面量会与用户已保存的模板键脱节。

    /** 文件导入解析 · 世界观。 */
    String CODE_PROJECT_IMPORT = "project_import";

    /** 文件导入解析 · 角色。 */
    String CODE_PROJECT_IMPORT_CHARACTERS = "project_import_characters";

    /** 文件导入解析 · 世界观字段。 */
    String CODE_PROJECT_IMPORT_FIELD = "project_import_field";

    /** 世界观文件 · 总结分段。 */
    String CODE_WORLD_SEGMENT = "world_segment";

    /** 世界观文件 · 角色完整分离。 */
    String CODE_WORLD_SEGMENT_CHARACTERS = "world_segment_characters";

    /** 世界时间推断（从世界观文本推开始时点）。 */
    String CODE_WORLD_TIME_INFER = "world_time_infer";

    /** 世界名与简介建议。 */
    String CODE_WORLD_META_SUGGEST = "world_meta_suggest";

    // ==================== 记忆 / 学习 / 计划 / 判定（agent 与 ops 的真实消费方） ====================
    // 与上同源：编码是模板目录主键。这批码原先由 agent/decision/ops 直连 PromptTemplateService 的
    // 静态常量读取，迁出后必须由目录侧持有——否则「换模板实现」时键会跟着调用方一起漂移，
    // 而拼错的键不会报错，只会静默落回默认模板。

    /** 反思（学习环节）。 */
    String CODE_REFLECTION = "reflection";

    /** 记忆抽取。 */
    String CODE_MEMORY_EXTRACT = "memory_extract";

    /** 记忆摘要。 */
    String CODE_MEMORY_SUMMARIZE = "memory_summarize";

    /** 记忆抽取复核。 */
    String CODE_MEMORY_EXTRACT_REVIEW = "memory_extract_review";

    /** 自主对话节拍（剧集编排）。 */
    String CODE_AUTONOMOUS_CHAT_BEAT = "autonomous_chat_beat";

    /** 演化编排。 */
    String CODE_EVOLUTION = "evolution_orchestrator";

    /** 演化调度。 */
    String CODE_EVOLUTION_SCHEDULE = "evolution_schedule";

    /** 计划重排。 */
    String CODE_PLAN_REPLAN = "plan_replan";

    /** A/B 判定（决策层）。 */
    String CODE_DECISION_AB_JUDGE = "decision_ab_judge";

    /** 行为判定（评估域）。 */
    String CODE_BEHAVIOR_JUDGE = "behavior_judge";

    // ==================== 地图生成（map 的 6 个场景码） ====================
    // 与上面三段同源：编码是模板目录的主键。这 6 个码原先由 map 直连 PromptTemplateService 的
    // 静态常量读取，迁出后必须由目录侧持有——否则「换模板实现」时键会跟着调用方一起漂移。

    /** 世界地图生成（S1 结构图：地形/水域/植被/聚落）。 */
    String CODE_WORLD_MAP_GENERATE = "world_map_generate";

    /** 世界地图 · 世界档案（地理参数）。 */
    String CODE_WORLD_MAP_PROFILE = "world_map_profile";

    /** 世界地图 · 世界→地图契约（区域与设施）。 */
    String CODE_WORLD_MAP_BRIEF = "world_map_brief";

    /** 世界地图 · 路网拓扑（只给连接关系）。 */
    String CODE_WORLD_MAP_ROADS = "world_map_roads";

    /** 世界地图 · 建筑资产类型库。 */
    String CODE_WORLD_MAP_ASSETS = "world_map_assets";

    /** 途中轻量交互（是否停下搭话）。 */
    String CODE_MOVE_ENCOUNTER = "move_encounter";

    /** 角色卡建档（两段式段 A/段 B 的用户提示词）。 */
    String CODE_CARD_GEN = "character_card_gen";

    /** 单聊系统提示词。 */
    String CODE_DIALOG = "dialog_system";

    /** 群聊编排。 */
    String CODE_GROUP = "group_orchestrator";

    /** 行动生成。 */
    String CODE_ACTION = "action_gen";

    /** 关系生成。 */
    String CODE_RELATION_GEN = "relation_gen";

    /** 关系润色。 */
    String CODE_RELATION_REFINE = "relation_refine";

    /** 人群分类生成。 */
    String CODE_CROWD_CATEGORY = "crowd_category_gen";

    /** 普通居民批量生成。 */
    String CODE_CROWD_NPC_GEN = "ordinary_npc_gen";

    /** 人群日程（项目级）。 */
    String CODE_CROWD_SCHEDULE_PROJECT = "crowd_schedule_project";

    /** 人群日程（归属级）。 */
    String CODE_CROWD_SCHEDULE_AFFILIATION = "crowd_schedule_affiliation";

    /** 世界事件润色。 */
    String CODE_WORLD_EVENT_POLISH = "world_event_polish";

    /** 叙事导演 · 当日节拍计划（选线后把线推进一步的意图/阻碍/转折/收束关键词）。 */
    String CODE_NARRATIVE_BEAT_PLAN = "narrative_beat_plan";

    /** 叙事导演 · 今日故事（当日节拍与真实证据写成 3~5 句）。 */
    String CODE_NARRATIVE_DAY_RENDER = "narrative_day_render";

    /** 每日计划。 */
    String CODE_PLAN_DAY = "plan_day";

    /** 情绪评估。 */
    String CODE_NPC_EMOTION_EVAL = "npc_emotion_eval";

    /** 人群行动决策。 */
    String CODE_NPC_CROWD_DECISION = "npc_crowd_decision";

    /** 打断恢复。 */
    String CODE_INTERRUPT_RESUME = "interrupt_resume";

    /** 打断探测。 */
    String CODE_INTERRUPT_PROBE = "interrupt_probe";

    /**
     * 角色档案逐维生成（growth 建档； 从 {@code PromptTemplateService.CODE_PERSONA_DIM} 迁入）。
     *
     * <p><b>为什么码值放在契约里</b>：场景码是「模板资产的名字」，与模板内容同属 platform 的 P15；
     * growth 要调用却没资格依赖 platform 的具体类。码值留在提供方类上，调用方就只能拿字符串硬编码——
     * 那是拼写错误静默落默认模板的开始（历史事故：三个场景码各写一遍、两处拼错）。</p>
     */
    String CODE_PERSONA_DIM = "persona_dim_generate";

    /** 角色目标 AI 生成（planning； 从 {@code PromptTemplateService.CODE_GOAL_GEN} 迁入）。 */
    String CODE_GOAL_GEN = "goal_gen";

    /**
     * 渲染用户提示词（用户级 → 项目级 → 内置默认三层回退）。
     *
     * @param userId 用户 ID（可空：取内置默认）
     *
     * @param projectId 项目 ID（可空）
     *
     * @param code 模板编码（见本接口常量）
     *
     * @param vars 模板变量（非空；无变量用 {@link PromptVars#empty()}）
     *
     * @return 渲染后的用户提示词（永不 {@code null}；模板缺失时返回内置兜底文本）
     */
    String render(Long userId, Long projectId, String code, PromptVars vars);

    /**
     * 渲染系统提示词（同一套三层回退）。
     *
     * <p>与 {@link #render} 分成两个方法而不是加一个 flag：调用方常常只想要系统提示词
     * （例如档位判定只要「只输出 JSON」那一句），合成一个方法会让「我只要 system」变成
     * 一次无用的 user 渲染。</p>
     *
     * @param userId 用户 ID（可空）
     *
     * @param projectId 项目 ID（可空）
     *
     * @param code 模板编码
     *
     * @param vars 模板变量（可空；{@code null} 等价于空变量）
     *
     * @return 渲染后的系统提示词（可能为空串；调用方负责兜底）
     */
    String systemMessage(Long userId, Long projectId, String code, PromptVars vars);

    /**
     * 读取场景的采样温度（模板登记值；未登记回退注册表缺省）。
     *
     * <p><b>为什么温度也要过契约</b>：温度/输出额度是<b>模板登记</b>的一部分（{@code PromptSpecRegistry}
     * 按场景码登记契约类型 + 温度 + 额度），调用方拿不到它就只能自己写死一个数字；写死的数字在改模板
     * 登记项时不会跟着变，于是同一个场景在两条链路里用两种温度。世界侧的对话摘要与世界展望都因此
     * 直连过注册表——这是迁移期最后一处「为一个常量而 import 实现」。</p>
     *
     * @param code 模板编码（见本接口常量）
     *
     * @return 采样温度（永不为 {@code null}；未登记返回注册表缺省）
     */
    double temperatureOf(String code);

    /**
     * 读取场景的输出 token 额度（模板登记值；未登记回退注册表缺省）。
     *
     * @param code 模板编码（见本接口常量）
     *
     * @return 输出 token 上限（永不为 {@code null}；未登记返回注册表缺省）
     */
    int maxOutputTokensOf(String code);

    /**
     * 全部内置模板编码（Prompt 巡检页的清单来源）。
     *
     * @return 编码集合（不可变；无内置返回空集）
     */
    java.util.Set<String> builtinCodes();

    /**
     * 内置模板显示名（未登记时返回编码本身）。
     *
     * @param code 模板编码
     *
     * @return 显示名
     */
    String builtinName(String code);

    /**
     * 模板分类键（供巡检页分组；未登记返回兜底分类）。
     *
     * @param code 模板编码
     *
     * @return 分类键
     */
    String categoryOf(String code);
}
