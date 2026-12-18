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

package com.holzyn.actor.domain.project.service;

import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.shared.util.TokenEstimator;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.dto.ai.AiUsageRecord;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.domain.project.dto.WorldMetaDraftDTO;
import com.holzyn.actor.domain.project.vo.WorldMetaSuggestVO;
import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/**
 * 世界名与世界简介 AI 建议（新建世界向导「世界名与简介」步）。
 *
 * <p><b>为什么需要它</b>：创意发散生成的世界观是一大段设定（六个分节、上万字），
 * 但世界画廊卡片只有两个短字段——世界名与一句话简介。让用户从一万字里自己憋一句
 * 简介是把 AI 的产物成本转嫁给用户；这里由 AI 反推两个字段并<b>硬约束字数</b>
 * （名字 6-14 字、简介 60-100 字），用户仍可在表单里改写，落库取用户最终值。</p>
 *
 * <p><b>场景码</b>：{@code world_meta_suggest}（PromptSpecRegistry 已登记 + PromptTemplateService
 * 内置模板版本留痕；本服务按内置模板口径内联组装，运行时零模板库依赖，
 * 与 {@code PlayerProfileGenService} 同模式）。</p>
 *
 * <p><b>失败语义</b>：世界观设定缺失 → 400 中文提示；AI 失败/输出不可解析 → 抛
 * {@link AiCallException}（全局处理器转中文提示），由前端提示用户手填。</p>
 *
 * <p><b>架构不变量</b>：含 AI 调用，<b>不得</b>带 {@code @Transactional}（AGENTS §8.1.1）。</p>
 *
 * <p>所属模块：domain/project（项目与世界初始化）</p>
 */
@Slf4j
@Service
public class WorldMetaSuggestService {

    /** 场景码（trace / 路由 / 模板版本留痕） */
    public static final String SCENE_WORLD_META_SUGGEST = "world_meta_suggest";

    /** 世界名最短字数 */
    public static final int NAME_MIN = 6;

    /** 世界名最长字数 */
    public static final int NAME_MAX = 14;

    /** 世界简介最短字数 */
    public static final int SUMMARY_MIN = 60;

    /** 世界简介最长字数 */
    public static final int SUMMARY_MAX = 100;

    /** 送入 AI 的单字段最大长度（防止 prompt 撑爆；设定正文本来就长千字量级） */
    private static final int FIELD_MAX = 1200;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /** AI 网关（非流式） */
    @Lazy
    @Autowired
    private AiGateway aiChatGateway;

    /** 提示词目录（P15；：替代 PromptSpecRegistry / PromptTemplateService 的采样登记读面） */
    @Lazy
    @Autowired
    private PromptCatalog promptCatalog;

    /** AI 追踪（P25；：替代 AiCallContext 静态调用） */
    @Lazy
    @Autowired
    private TraceContextPort traceContextPort;

    /** 用量记账（P22；：替代 UsageLogService） */
    @Autowired
    private UsageMeter usageMeter;

    /** 世界观设定（唯一输入源） */
    @Autowired
    private WorldSeedPort worldSeedPort;

    /**
     * 根据项目最新世界观设定，生成世界名与世界简介建议（不写库）。
     *
     * @param userId    用户 ID（用量记账归属）
     * @param projectId 项目 ID
     *
     * @return 建议结果（name / summary 已按字数约束规整）
     *
     * @throws BizException    世界观设定不存在
     * @throws AiCallException AI 未配置 / 调用失败 / 输出不可解析
     */
    public WorldMetaSuggestVO suggest(Long userId, Long projectId) {
        WorldSettingView setting = java.util.Optional.ofNullable(worldSeedPort.latestSetting(projectId))
                .orElseThrow(() -> new BizException(400, "该项目还没有世界观设定，无法自动生成世界名与简介"));
        return doSuggest(userId, projectId, setting.getName(), fieldsOf(setting));
    }

    /**
     * 依据「尚未落库的世界观草稿」生成世界名与世界简介建议（不写库、不读库）。
     *
     * <p><b>为什么需要这个入口</b>：创意发散刚生成完六维产物时，设定还只在前端内存里
     * （落库发生在用户点「下一步」触发的 {@code POST /api/worldgen/tasks/{id}/confirm}），
     * 此时调 {@link #suggest} 会因「该项目还没有世界观设定」直接 400 —— 新建向导第一步的
     * 世界名就只能退化成「题材·创意前 20 字」的字符串拼接，既不像世界名，也会超出 14 字上限。</p>
     *
     * <p>这里直接吃草稿字段，AI 从设定里重新起名（草稿没给名时不吃参考名，避免回声复用）。</p>
     *
     * @param userId    用户 ID（用量记账归属）
     *
     * @param projectId 项目 ID（仅用于 AI 调用的项目归属/注入上下文，可空）
     *
     * @param draft     世界观草稿（全字段可选）
     *
     * @return 建议结果（name / summary 已按字数约束规整）
     *
     * @throws BizException    草稿为空
     * @throws AiCallException AI 未配置 / 调用失败 / 输出不可解析
     */
    public WorldMetaSuggestVO suggestFromDraft(Long userId, Long projectId, WorldMetaDraftDTO draft) {
        if (draft == null) {
            throw new BizException(400, "缺少世界观草稿，无法生成世界名与简介");
        }
        return doSuggest(userId, projectId, draft.name(), fieldsOf(draft));
    }

    /** 生成建议的公共实现：拼提示 → 调 AI → 解析规整 → 记账。 */
    private WorldMetaSuggestVO doSuggest(Long userId, Long projectId, String fallbackName, List<Field> fields) {
        if (fields.isEmpty()) {
            throw new BizException(400, "世界观内容为空，无法自动生成世界名与简介");
        }
        String userPrompt = userPrompt(fields);
        double temperature = promptCatalog.temperatureOf(SCENE_WORLD_META_SUGGEST);
        int maxTokens = promptCatalog.maxOutputTokensOf(SCENE_WORLD_META_SUGGEST);
        AiChatRequest request = new AiChatRequest(null,
                List.of(new AiChatRequest.ChatMessage("system", systemPrompt()),
                        new AiChatRequest.ChatMessage("user", userPrompt)),
                temperature, maxTokens, false);
        AiChatResult result;
        try {
            result = traceContextPort.traceAiCall(SCENE_WORLD_META_SUGGEST, null,
                            (Supplier<AiChatResult>) () -> aiChatGateway.chatCompletion(userId, projectId, null, request));
        } catch (AiCallException e) {
            throw new AiCallException("世界名与简介生成失败：" + e.getMessage(), e);
        } catch (Exception e) {
            log.warn("[世界命名] AI 调用异常（{}）：{}", SCENE_WORLD_META_SUGGEST, e.getMessage());
            throw new AiCallException("世界名与简介生成失败：" + e.getMessage(), e);
        }
        String text = result == null || result.content() == null ? "" : result.content().trim();
        WorldMetaSuggestVO vo = parse(text, fallbackName);
        if (vo == null) {
            throw new AiCallException("AI 未返回有效的世界名与简介，请手动填写");
        }
        recordUsage(userId, result, request, text);
        return vo;
    }

    /** 提示词里的一个设定分节。 */
    private record Field(String label, String value) {
    }

    /** Stored setting to prompt sections, in the legacy order so the prompt does not drift. */
    private static List<Field> fieldsOf(WorldSettingView s) {
        List<Field> f = new ArrayList<>(9);
        f.add(new Field("World name", s.getName()));
        f.add(new Field("Genre", com.holzyn.actor.shared.view.WorldCategory.labelOf(s.getGenre(), s.language())));
        f.add(new Field("Era", s.getEra()));
        f.add(new Field("Geography", s.getGeography()));
        f.add(new Field("Factions", s.getFactions()));
        f.add(new Field("Rules", s.getMagicSystem()));
        f.add(new Field("Culture", s.getCulture()));
        f.add(new Field("History", s.getHistory()));
        f.add(new Field("Notes", s.getFreeText()));
        return f;
    }

    /** Unsaved draft to prompt sections; the name is left out because naming it is the model's job. */
    private static List<Field> fieldsOf(WorldMetaDraftDTO d) {
        List<Field> f = new ArrayList<>(8);
        f.add(new Field("Genre", com.holzyn.actor.shared.view.WorldCategory.labelOf(d.genre(),
                com.holzyn.actor.shared.i18n.RequestLanguage.resolve(
                        com.holzyn.actor.shared.view.ContentLanguage.DEFAULT))));
        f.add(new Field("World mode", d.worldMode()));
        f.add(new Field("Era", d.era()));
        f.add(new Field("Geography", d.geography()));
        f.add(new Field("Factions", d.factions()));
        f.add(new Field("Rules", d.magicSystem()));
        f.add(new Field("Culture", d.culture()));
        f.add(new Field("History", d.history()));
        f.add(new Field("Notes", d.freeText()));
        f.removeIf(x -> x.value() == null || x.value().isBlank());
        return f;
    }

    /** System prompt: same wording as the built-in world_meta_suggest template. */
    private String systemPrompt() {
        return """
                You are a world namer: name a fictional world and write its gallery blurb, respecting the length
                limits and the JSON-only constraint strictly.
                Output a single JSON object: {"name":"world name","summary":"world blurb"}
                """;
    }

    /** User prompt: the setting sections compressed into readable input. */
    private String userPrompt(List<Field> fields) {
        StringBuilder sb = new StringBuilder();
        sb.append("[Task]\nName the world described below and write one line for its gallery blurb.\n[Input]\n");
        for (Field f : fields) {
            appendField(sb, f.label(), f.value());
        }
        sb.append("\n[Requirements]\n");
        sb.append("1. name is ").append(NAME_MIN).append("-").append(NAME_MAX)
                .append(" characters in a Chinese world and 2-4 words otherwise; a short subtitle may follow, "
                        + "with no pile-up of punctuation and no reuse of the genre word.\n");
        sb.append("2. summary is ").append(SUMMARY_MIN).append("-").append(SUMMARY_MAX)
                .append(" characters in a Chinese world and one or two sentences otherwise, saying in one breath "
                        + "what this world is plus its most distinctive conflict; no bullet points, no line breaks.\n");
        sb.append("3. Invent nothing that contradicts the world setting.\n");
        sb.append("[Output]\nOutput JSON only: {\"name\":\"...\",\"summary\":\"...\"}\n");
        return sb.toString();
    }

    /** Append one section, skipped when blank and clipped when overlong. */
    private void appendField(StringBuilder sb, String label, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        String v = value.trim();
        if (v.length() > FIELD_MAX) {
            v = v.substring(0, FIELD_MAX) + "...";
        }
        sb.append(label).append(": ").append(v).append('\n');
    }

    /**
     * 解析 AI 输出并按字数约束规整；不可解析返回 null。
     *
     * <p>字数不达标时的处理：名字超长截断、简介超长按句读截断；短于下限不补写
     * （补写只会得到注水文案），仍返回给用户改写。</p>
     */
    private WorldMetaSuggestVO parse(String text, String fallbackName) {
        if (text == null || text.isBlank()) {
            return null;
        }
        JsonNode root = tryRead(text);
        if (root == null) {
            int s = text.indexOf('{');
            int e = text.lastIndexOf('}');
            if (s >= 0 && e > s) {
                root = tryRead(text.substring(s, e + 1));
            }
        }
        if (root == null || !root.isObject()) {
            return null;
        }
        String name = root.path("name").asString("").trim();
        String summary = root.path("summary").asString("").trim();
        name = normalizeName(name, fallbackName);
        summary = normalizeSummary(summary);
        if (name.isBlank() || summary.isBlank()) {
            return null;
        }
        return new WorldMetaSuggestVO(name, summary);
    }

    /** 名字规整：去引号/换行，超长截断；模型没给名字时回退参考名（草稿场景可为空） */
    private static String normalizeName(String name, String fallbackName) {
        String v = oneLine(name);
        if (v.isBlank()) {
            v = oneLine(fallbackName);
        }
        if (v.length() > NAME_MAX) {
            v = v.substring(0, NAME_MAX);
        }
        return v;
    }

    /** 简介规整：单行、超长按句读截断到上限 */
    private static String normalizeSummary(String summary) {
        String v = oneLine(summary);
        if (v.length() <= SUMMARY_MAX) {
            return v;
        }
        String cut = v.substring(0, SUMMARY_MAX);
        int lastBreak = Math.max(cut.lastIndexOf('。'), Math.max(cut.lastIndexOf('；'), cut.lastIndexOf('，')));
        return lastBreak >= SUMMARY_MIN ? cut.substring(0, lastBreak + 1) : cut;
    }

    /** 去首尾引号、压缩空白为单行 */
    private static String oneLine(String raw) {
        if (raw == null) {
            return "";
        }
        String v = raw.replace("\r", "").replace("\n", " ").trim();
        while (v.startsWith("\"") || v.startsWith("“") || v.startsWith("「")) {
            v = v.substring(1).trim();
        }
        while (v.endsWith("\"") || v.endsWith("”") || v.endsWith("」")) {
            v = v.substring(0, v.length() - 1).trim();
        }
        return v.replaceAll("\\s{2,}", " ").trim();
    }

    private static JsonNode tryRead(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (Exception e) {
            return null;
        }
    }

    /** 用量记账（scene=world_meta_suggest；失败仅告警不阻断） */
    private void recordUsage(Long userId, AiChatResult result, AiChatRequest request, String text) {
        try {
            Integer in = result.promptTokens() != null ? result.promptTokens()
                    : TokenEstimator.estimatePromptTokens(request.messages());
            Integer out = result.completionTokens() != null ? result.completionTokens()
                    : TokenEstimator.estimateTokens(text);
            usageMeter.record(new AiUsageRecord(userId, null, null,
                    result.providerId(), result.model(), SCENE_WORLD_META_SUGGEST, in, out,
                    result.cacheHitTokens(), result.cacheMissTokens(), null));
        } catch (Exception e) {
            log.warn("[世界命名] 用量记账失败（忽略）：{}", e.getMessage());
        }
    }
}
