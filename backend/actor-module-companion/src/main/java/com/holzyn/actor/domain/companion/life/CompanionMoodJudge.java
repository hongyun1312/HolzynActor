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

package com.holzyn.actor.domain.companion.life;

import com.holzyn.actor.domain.companion.ai.CompanionAiClient;
import com.holzyn.actor.domain.companion.ai.CompanionScenes;
import com.holzyn.actor.domain.companion.bond.CompanionBondMilestones;
import com.holzyn.actor.domain.companion.bond.CompanionBondRules;
import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.entity.CompanionBondLog;
import com.holzyn.actor.domain.companion.entity.CompanionMessage;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.json.CompanionJson;
import com.holzyn.actor.domain.companion.persona.CompanionPrompts;
import com.holzyn.actor.shared.dto.CompanionMoodDimView;
import com.holzyn.actor.shared.dto.CompanionStatusView;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 聊完一轮之后判断她的心情怎么变。
 *
 * <p><b>为什么不是"对话里顺手判断"</b>：判断要再调一次模型，而用户此刻在等她的回复。把判断放在回复
 * 之后、且失败不影响已经发出去的话，才能做到"心情是真的，但不会拖慢她说话"。</p>
 *
 * <p><b>为什么返回判定结果</b>：调用方要记日志与用量；更重要的是测试要能断言"这句话让她的心情
 * 往哪边动了"，而不是只能断言"状态行变了"。</p>
 *
 * <p><b>为什么模型给出的值还要夹一遍</b>：提示词里写的是 −15~15，模型仍可能回 −40 或字符串。
 * 夹取与类型校验放在这里，是因为"模型不守约"是常态而不是异常。</p>
 */
@Service
public class CompanionMoodJudge {

    private static final Logger log = LoggerFactory.getLogger(CompanionMoodJudge.class);

    /** 模型给的基调变化上限（提示词口径）。 */
    static final int MODEL_DELTA_LIMIT = 15;

    /** 瞬态情绪单次变化范围。 */
    static final int DIM_GAIN_LIMIT = 40;

    /** 瞬态情绪单次下降范围。 */
    static final int DIM_LOSS_LIMIT = -30;

    /** 置信度缺省值。 */
    private static final int DEFAULT_CONFIDENCE = 60;

    /** 判定时带上的最近消息条数（约六轮）：只给"这一轮"判不出方向，尤其是被冷落后的回暖。 */
    public static final int CONTEXT_MESSAGES = 12;

    /** 单条消息进提示词的最大长度（判定看语气，不需要全文）。 */
    private static final int LINE_MAX_CHARS = 120;

    /** 兜底单条上限（没有历史时只给这一轮）。 */
    private static final int TURN_MAX_CHARS = 300;

    /** 提示词里的时间格式。 */
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

    // 判定口径在 prompts/companion_mood/system.md：只描述"怎么判"，不掺人设——人设由主提示词负责。

    private final CompanionLifeService life;
    private final CompanionAiClient ai;
    private final CompanionBondService bond;

    public CompanionMoodJudge(CompanionLifeService life, CompanionAiClient ai, CompanionBondService bond) {
        this.life = life;
        this.ai = ai;
        this.bond = bond;
    }

    /**
     * 判断并施加一次心情变化（模型不可用或输出不合法时退回规则化）。
     *
     * @param profile 角色主档（非空）
     *
     * @param nowEpochMs 当前时刻（Unix 毫秒）
     *
     * @param recent 最近的对话（按时间正序，含本轮；可空）
     *
     * @param userText 用户说的话
     *
     * @param replyText 她刚才回的（可空；「不回」时为空）
     *
     * @return 判定结果（非空；没有变化时 {@code changed()==false}）
     */
    public CompanionMoodRules.Verdict judge(CompanionProfile profile, long nowEpochMs,
                                            List<CompanionMessage> recent,
                                            String userText, String replyText, Long messageId) {
        ModelResult model = fromModel(profile, nowEpochMs, recent, userText, replyText);
        CompanionMoodRules.Verdict verdict = model == null || !model.mood().changed()
                ? CompanionMoodRules.judge(userText) : model.mood();
        if (model == null) {
            log.debug("[companion] 判定退回规则化：companion={}", profile.getId());
        }
        // 即使这一轮"没什么变化"也要施加一次：心情会随时间回归，采样点也靠这次落库才存在。
        // 只把非零变化写下去的旧口径，结果是"平淡的那几天在曲线上完全消失"。
        Integer confidence = verdict.fromModel() ? DEFAULT_CONFIDENCE : null;
        life.applyMood(profile.getId(), nowEpochMs, verdict.delta(), verdict.dims(),
                CompanionMoodModel.SOURCE_CHAT, verdict.reason(), confidence);
        applyBond(profile, nowEpochMs, model, userText, messageId);
        return verdict.changed() ? verdict : CompanionMoodRules.Verdict.NONE;
    }

    /**
     * 把这一轮的关系变化交给养成服务。
     *
     * <p><b>为什么和心情共用一次调用</b>：两者读的是同一段对话、同一个时刻，再调一次模型等于
     * 为同一份上下文付两次钱；而陪伴的小时预算只有 6 次，多一次判定就会把主对话挤到降级分支。</p>
     *
     * <p><b>为什么模型没给出 bond 块时不补判</b>：模型明确回了"这轮没什么变化"，此时再用词表
     * 找补，会把"她没被这句话打动"改成"她其实被打动了"——判定权应该只有一个。</p>
     */
    private void applyBond(CompanionProfile profile, long nowEpochMs, ModelResult model,
                           String userText, Long messageId) {
        int intimacyDelta;
        int rapportDelta;
        String milestone;
        String reason;
        String source = CompanionBondLog.SOURCE_CHAT;
        if (model != null) {
            intimacyDelta = model.intimacyDelta();
            rapportDelta = model.rapportDelta();
            milestone = model.milestone();
            reason = model.bondReason();
        } else {
            CompanionBondRules.Verdict fallback = CompanionBondRules.judge(userText);
            intimacyDelta = fallback.intimacyDelta();
            rapportDelta = fallback.rapportDelta();
            milestone = CompanionBondMilestones.NONE;
            reason = fallback.reason();
            source = CompanionBondLog.SOURCE_RULE;
        }
        boolean noMilestone = milestone == null || milestone.isBlank()
                || CompanionBondMilestones.NONE.equalsIgnoreCase(milestone);
        if (intimacyDelta == 0 && rapportDelta == 0 && noMilestone) {
            return;
        }
        bond.apply(profile.getId(), nowEpochMs, intimacyDelta, rapportDelta,
                noMilestone ? null : milestone, reason, messageId, source);
    }

    /** 调模型判定；不可用/解析失败/无变化时返回 null 交给规则化。 */
    private ModelResult fromModel(CompanionProfile profile, long nowEpochMs,
                                  List<CompanionMessage> recent,
                                  String userText, String replyText) {
        if (!ai.available() || userText == null || userText.isBlank()) {
            return null;
        }
        CompanionStatusView status = life.status(profile.getId(), nowEpochMs);
        StringBuilder context = new StringBuilder();
        context.append("她现在的心情：").append(status.moodLabel()).append("（").append(status.mood()).append("/100）");
        if (!status.dims().isEmpty()) {
            StringBuilder dims = new StringBuilder();
            for (CompanionMoodDimView dim : status.dims()) {
                dims.append(dims.length() == 0 ? "" : "、").append(dim.label()).append(dim.value());
            }
            context.append("，").append(dims);
        }
        context.append("\n\n").append(transcript(profile, recent, userText, replyText));
        String system = CompanionPrompts.system(CompanionScenes.MOOD, Map.of(
                "name", profile.getName() == null ? "她" : profile.getName(),
                "call_sign", profile.getCallSign() == null ? "他" : profile.getCallSign()));
        String reply = ai.complete(profile, CompanionScenes.MOOD, system, context.toString());
        JsonNode root = jsonOf(reply);
        if (root == null) {
            return null;
        }
        int delta = clamp(root.has("delta") && root.get("delta").isNumber()
                ? root.get("delta").intValue() : 0, -MODEL_DELTA_LIMIT, MODEL_DELTA_LIMIT);
        Map<String, Integer> dims = new LinkedHashMap<>();
        JsonNode rawDims = root.get("dims");
        if (rawDims != null && rawDims.isObject()) {
            for (String key : CompanionMoodModel.dimKeys()) {
                JsonNode value = rawDims.get(key);
                if (value != null && value.isNumber()) {
                    dims.put(key, clamp(value.intValue(), DIM_LOSS_LIMIT, DIM_GAIN_LIMIT));
                }
            }
        }
        String reason = root.has("reason") && root.get("reason").isString() ? root.get("reason").asText() : "";
        CompanionMoodRules.Verdict mood = new CompanionMoodRules.Verdict(delta, dims, reason, true);
        int intimacyDelta = 0;
        int rapportDelta = 0;
        String milestone = CompanionBondMilestones.NONE;
        String bondReason = "";
        JsonNode growth = root.get("bond");
        if (growth != null && growth.isObject()) {
            intimacyDelta = growth.has("intimacy_delta") && growth.get("intimacy_delta").isNumber()
                    ? growth.get("intimacy_delta").intValue() : 0;
            rapportDelta = growth.has("rapport_delta") && growth.get("rapport_delta").isNumber()
                    ? growth.get("rapport_delta").intValue() : 0;
            milestone = growth.has("milestone") && growth.get("milestone").isString()
                    ? growth.get("milestone").asText() : CompanionBondMilestones.NONE;
            bondReason = growth.has("reason") && growth.get("reason").isString()
                    ? growth.get("reason").asText() : "";
        }
        return new ModelResult(mood, intimacyDelta, rapportDelta, milestone, bondReason);
    }

    /**
     * 拼「最近的对话」：带时间与说话人，最后一条标记为刚发生的。
     *
     * <p><b>为什么不能只给这一轮</b>：一句"嗯"在一段热聊里是放松，在冷了三轮之后出现就是情绪；
     * 只看最后一问一答，模型只能按字面猜，判出来的 delta 与真实感受无关。
     * 历史读不到时退回只给这一轮——宁可判得保守，也不要因为一次读库失败让心情完全不更新。</p>
     *
     * @param profile 角色主档
     *
     * @param recent 最近的对话（含本轮；可空）
     *
     * @param userText 本轮用户输入（兜底用）
     *
     * @param replyText 本轮她的回复（兜底用）
     *
     * @return 提示词里的对话段
     */
    private String transcript(CompanionProfile profile, List<CompanionMessage> recent,
                              String userText, String replyText) {
        String callSign = profile.getCallSign() == null ? "他" : profile.getCallSign();
        List<CompanionMessage> window = tail(recent);
        if (window.isEmpty()) {
            StringBuilder fallback = new StringBuilder("刚才的对话：\n").append(callSign).append("：")
                    .append(clip(userText, TURN_MAX_CHARS));
            if (replyText != null && !replyText.isBlank()) {
                fallback.append("\n我：").append(clip(replyText, TURN_MAX_CHARS));
            }
            return fallback.toString();
        }
        StringBuilder out = new StringBuilder("最近的对话（").append(window.size())
                .append(" 条，按时间正序，最后一条是刚发生的）：\n");
        for (CompanionMessage message : window) {
            String content = clip(oneLine(message.getContent()), LINE_MAX_CHARS);
            if (content.isEmpty()) {
                continue;
            }
            if (message.getCreatedAt() != null) {
                out.append('[').append(message.getCreatedAt().format(CLOCK)).append("] ");
            }
            out.append(CompanionMessage.ROLE_USER.equals(message.getRole()) ? callSign : "我")
                    .append('：').append(content).append('\n');
        }
        return out.toString().trim();
    }

    /** 取最近 {@link #CONTEXT_MESSAGES} 条（null/空安全）。 */
    private static List<CompanionMessage> tail(List<CompanionMessage> recent) {
        if (recent == null || recent.isEmpty()) {
            return List.of();
        }
        int from = Math.max(0, recent.size() - CONTEXT_MESSAGES);
        return recent.subList(from, recent.size());
    }

    /** 多行消息压成一行：判定看语气，换行只会把条数与说话人搅乱。 */
    private static String oneLine(String text) {
        return text == null ? "" : text.replaceAll("\\s+", " ").trim();
    }

    /** 从模型回复里抠出 JSON 对象（容忍代码块围栏与前后废话）。 */
    private static JsonNode jsonOf(String reply) {
        if (reply == null || reply.isBlank()) {
            return null;
        }
        int start = reply.indexOf('{');
        int end = reply.lastIndexOf('}');
        if (start < 0 || end <= start) {
            return null;
        }
        return CompanionJson.read(reply.substring(start, end + 1));
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String clip(String text, int max) {
        String value = text == null ? "" : text.trim();
        return value.length() <= max ? value : value.substring(0, max);
    }

    /**
     * 一次模型判定的完整结果。
     *
     * @param mood          心情判定
     *
     * @param intimacyDelta 亲密度增量（未钳制，由养成服务收敛）
     *
     * @param rapportDelta  默契增量（未钳制）
     *
     * @param milestone     里程碑候选键（{@code none} 表示没有）
     *
     * @param bondReason    她心里关于关系的一句话
     */
    private record ModelResult(CompanionMoodRules.Verdict mood, int intimacyDelta, int rapportDelta,
                               String milestone, String bondReason) {
    }
}
