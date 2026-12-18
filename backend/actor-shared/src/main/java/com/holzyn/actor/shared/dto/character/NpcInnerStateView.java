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

package com.holzyn.actor.shared.dto.character;

/**
 * 角色内部状态全量投影（P02 的「沙盘富化」面）。
 *
 * <p><b>谁提供</b>：{@code npc} 插件（{@code actor_npc_state}）。
 * <b>谁消费</b>：map 的沙盘状态行富化——{@code SandboxStateVO} 的需求条与情绪气泡，
 * 以及 {@code npc:state} 事件的载荷。</p>
 *
 * <p><b>为什么又有一个 13 列的状态视图（{@link NpcStateView} 只有 4 列）</b>：两者的读者不同。
 * {@link NpcStateView} 的读者是 world 的<b>判断</b>（还有没有体力做这件事、挨了一下还剩多少），
 * 所以只投影判断真正用到的那几列；本视图的读者是<b>前端渲染</b>（需求条五格 + 心情 + PAD 三维 +
 * 紧急度文案），一列少一个条就空着。把两者合成一个「大视图」会让 world 顺手能读 13 列——
 * 判断口径又会在别的模块里长出第二份。宁可两个视图各自按读者裁剪。</p>
 *
 * <p><b>为什么数值全部可空</b>：数据库列可空（历史行没有情绪值），且「没有值」与「等于 0」
 * 在渲染上不同（{@code mood=null} 不画心情图标，{@code mood=0} 画「低落」）。投影不做 0 兜底。</p>
 *
 * <p><b>加第 14 列 {@code lastAction}</b>：project 的助手「角色当前状态」工具要回答
 * 「他刚才在做什么」，这句话只存在 {@code actor_npc_state.last_action}，而该列的写入面
 * （{@code NpcStatePort#markLastAction}）本来就在本端口里——读侧缺列等于让调用方绕过契约直连
 * {@code NpcStateService.stateFor}（platform 入边的最后一处）。它和其余 13 列是同一行、同一读者
 * 家族（把状态行翻译成人能读的一段），不是第二份口径的诞生。</p>
 *
 * <p><b>加第 15 列 {@code activityState}</b>：dialogue 的群聊「清醒过滤」要判
 * 「这个成员现在是不是在睡」，规则读的是 {@code activity_state} 与 {@code last_action} 两列
 * （前者的休息档 + 后者的入睡关键词）。{@code last_action} 上一批已经进来了，缺的是它左边那一列；
 * 补列而不是新开一个 {@code activityStateOf(...)}：同一行、同一读者家族（把状态机翻译成一话），
 * 拆成方法只会让对话侧为了一次判定发两次查询。</p>
 *
 * <p><b>为什么把 {@code activityState} 放在最后而不是按库里列序插在 {@code lastAction} 前面</b>：
 * record 是位置构造，插在中间会让上一批刚落地的第 14 列移位、把 {@code lastAction} 悄悄换成别的
 * 语义（编译照过，值全错）。新增列一律追加在尾部——这是本视图第二次加列，规则就此固定下来。</p>
 *
 * @param hunger 饥饿 0~100（可空）
 *
 * @param thirst 口渴 0~100（可空）
 *
 * @param energy 精力 0~100（可空）
 *
 * @param bladder 排泄 0~100（可空）
 *
 * @param health 健康 0~100（可空）
 *
 * @param mood 心情值（可空）
 *
 * @param dominantEmotion 主导情绪（可空）
 *
 * @param emotionIntensity 情绪强度 0~100（可空）
 *
 * @param emotionPleasure 情绪愉悦度（PAD 的 P，可空）
 *
 * @param emotionArousal 情绪唤醒度（PAD 的 A，可空）
 *
 * @param emotionDominance 情绪支配度（PAD 的 D，可空）
 *
 * @param urgencyLevel 紧急度档位（可空）
 *
 * @param urgencyText 紧急度文案（可空）
 *
 * @param lastAction 最近行动文本（可空；{@code markLastAction} 写入的那一列）
 *
 * @param activityState 作息/行动状态机（{@code idle}/{@code walk}/{@code rest}…，可空）
 *
 * @param social 社交需求 0~100（可空；加第 16 列——决策层组装的 {@code SpaceNeedSnapshot}
 *        要七列需求（饥/渴/力/社交/心情/健康/紧迫文案），此前只有 {@code social} 不在投影上，
 *        让空间链路为了这一列回头直连 npc 的实体。同一行、同一读者家族，补列而不是开新方法）
 */
public record NpcInnerStateView(
        Integer hunger,
        Integer thirst,
        Integer energy,
        Integer bladder,
        Integer health,
        Integer mood,
        String dominantEmotion,
        Integer emotionIntensity,
        Double emotionPleasure,
        Double emotionArousal,
        Double emotionDominance,
        Integer urgencyLevel,
        String urgencyText,
        String lastAction,
        String activityState,
        Integer social
) {

    /**
     * 15 列兼容构造（{@code social} 缺省 {@code null}）。
     *
     * <p>与 {@code CharacterProfileView} / {@code CharacterBrainView} 同一条裁定：尾部加列 +
     * 兼容构造，既有 4 个构造点保持原义。</p>
     *
     * @param hunger 饥饿
     *
     * @param thirst 口渴
     *
     * @param energy 精力
     *
     * @param bladder 排泄
     *
     * @param health 健康
     *
     * @param mood 心情
     *
     * @param dominantEmotion 主导情绪
     *
     * @param emotionIntensity 情绪强度
     *
     * @param emotionPleasure 愉悦度
     *
     * @param emotionArousal 唤醒度
     *
     * @param emotionDominance 支配度
     *
     * @param urgencyLevel 紧急度档位
     *
     * @param urgencyText 紧急度文案
     *
     * @param lastAction 最近行动
     *
     * @param activityState 活动状态
     */
    public NpcInnerStateView(Integer hunger, Integer thirst, Integer energy, Integer bladder, Integer health,
                             Integer mood, String dominantEmotion, Integer emotionIntensity,
                             Double emotionPleasure, Double emotionArousal, Double emotionDominance,
                             Integer urgencyLevel, String urgencyText, String lastAction, String activityState) {
        this(hunger, thirst, energy, bladder, health, mood, dominantEmotion, emotionIntensity,
                emotionPleasure, emotionArousal, emotionDominance, urgencyLevel, urgencyText,
                lastAction, activityState, null);
    }
}
