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

package com.holzyn.actor.domain.growth.plugin;

import com.holzyn.actor.domain.growth.persona.ActorProfileRevision;
import com.holzyn.actor.domain.growth.persona.PersonaBits;
import com.holzyn.actor.domain.growth.persona.PersonaBootstrapService;
import com.holzyn.actor.domain.growth.persona.PersonaDims;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.PersonaPhysioViews;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.persona.service.PersonaRevisionService;
import com.holzyn.actor.domain.growth.persona.PersonaSchema;
import com.holzyn.actor.domain.growth.persona.PersonaSchemaValidator;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.growth.persona.PersonaValidationResult;
import com.holzyn.actor.shared.dto.growth.AbilityView;
import com.holzyn.actor.shared.dto.growth.SelfEfficacyEntryView;
import com.holzyn.actor.shared.dto.growth.SkillEntryView;
import com.holzyn.actor.shared.dto.growth.PersonaBootstrapView;
import com.holzyn.actor.shared.dto.growth.PersonaBriefView;
import com.holzyn.actor.shared.dto.growth.PersonaMetaView;
import com.holzyn.actor.shared.dto.growth.PersonaRevisionView;
import com.holzyn.actor.shared.dto.growth.PersonaValidationView;
import com.holzyn.actor.shared.dto.character.PhysioDimsView;
import com.holzyn.actor.shared.port.growth.PersonaPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 人格档案端口的过渡实现（落三条只读； 按 npc 的五条链路加宽； 随 growth 构件收口）。
 *
 * <p><b>为什么所有写路径都在这里解析 JSON</b>：契约层不让 {@code PersonaProfile} 过界
 * （它带 Jackson 注解与可变 setter，且 {@code shared} 零第三方依赖）。所以「编辑 / 回滚」
 * 在边界上是一段文本，到适配器才变成对象——这样解析失败也只发生在一个地方，
 * 错误文案与 legacy 的 400 响应同口径。</p>
 *
 * <p><b>为什么 {@code bootstrap} 的返回只要版本号</b>：两个调用方（角色卡生成、居民入库）
 * 真正用到的只有「有没有产出」与「产出的版本号」，它们写日志、决定是否继续。返回档案本体
 * 等于把 growth 的可变模型暴露成 npc 的公共返回值。</p>
 *
 * <p><b>为什么 {@code hasAnyDimContent} 自己实现</b>：legacy 里这段判定是
 * {@code OrdinaryNpcService} 的私有方法（11 维逐维判「有没有内容」），没有任何公开入口。
 * 它的语义是「档案存储态」而不是「MODULE/DER 维齐全」，与 {@code PersonaBootstrapService}
 * 的同名判定同口径——搬进适配器后，两个模块共用同一份实现，不再各写一遍。</p>
 */
public class PersonaPortAdapter implements PersonaPort {

    private static final Logger log = LoggerFactory.getLogger(PersonaPortAdapter.class);

    /** 人格档案领域服务（权威源）。 */
    private final PersonaService personaService;

    private final ObjectProvider<PersonaBootstrapService> bootstrapProvider;

    private final ObjectProvider<PersonaRevisionService> revisionProvider;

    private final ObjectProvider<PersonaSchemaValidator> validatorProvider;

    /**
     * 构造器。
     *
     * @param personaService 人格档案领域服务
     *
     * @param bootstrapProvider 两段式建档服务（可能不存在）
     *
     * @param revisionProvider 版本快照服务（可能不存在）
     *
     * @param validatorProvider 结构化校验器（可能不存在）
     */
    public PersonaPortAdapter(PersonaService personaService,
                              ObjectProvider<PersonaBootstrapService> bootstrapProvider,
                              ObjectProvider<PersonaRevisionService> revisionProvider,
                              ObjectProvider<PersonaSchemaValidator> validatorProvider) {
        this.personaService = personaService;
        this.bootstrapProvider = bootstrapProvider;
        this.revisionProvider = revisionProvider;
        this.validatorProvider = validatorProvider;
    }

    @Override
    public Optional<String> latestPersonaJson(Long characterId) {
        if (characterId == null) {
            return Optional.empty();
        }
        return personaService.latestPersonaJson(characterId);
    }

    @Override
    public String personaJsonOf(long characterId) {
        return personaService.personaJsonOf(characterId);
    }

    @Override
    public String renderShardsForScene(Long characterId, String scene) {
        if (characterId == null) {
            return "";
        }
        String shards = personaService.renderShardsForScene(characterId, scene);
        return shards == null ? "" : shards;
    }

    @Override
    public List<String> textsOf(long characterId, String... path) {
        JsonNode root = personaRoot(characterId);
        if (root == null) {
            return List.of();
        }
        return PersonaBits.texts(root, path);
    }

    @Override
    public String textOf(long characterId, String fallback, String... path) {
        JsonNode root = personaRoot(characterId);
        if (root == null) {
            return fallback;
        }
        return PersonaBits.textOr(root, fallback, path);
    }

    @Override
    public List<String> newTextsOf(long characterId, List<String> existing, int max, String... path) {
        JsonNode root = personaRoot(characterId);
        if (root == null) {
            return List.of();
        }
        // 用 PersonaBits.appendAll 的语义（去重 + 封顶），但把结果作为「待追加」返回而不是原地改
        List<String> probe = existing == null ? new ArrayList<>() : new ArrayList<>(existing);
        int before = probe.size();
        PersonaBits.appendAll(probe, max, root, path);
        return new ArrayList<>(probe.subList(before, probe.size()));
    }

    /**
     * 档案 JSON 根节点（解析失败/无档案返回 {@code null}）。
     *
     * @param characterId 角色 ID
     *
     * @return JSON 根或 null
     */
    private JsonNode personaRoot(long characterId) {
        String json = personaService.latestPersonaJson(characterId).orElse(null);
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return PersonaJson.mapper().readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    @Override
    public AbilityView abilityOf(long characterId) {
        String json = personaService.latestPersonaJson(characterId).orElse(null);
        if (json == null || json.isBlank()) {
            return AbilityView.EMPTY;
        }
        PersonaProfile profile = PersonaJson.readQuietly(json);
        if (profile == null || profile.getDims() == null || profile.getDims().getAbility() == null) {
            return AbilityView.EMPTY;
        }
        PersonaDims.Ability ab = profile.getDims().getAbility();
        List<SkillEntryView> skills = new ArrayList<>();
        if (ab.getSkills() != null) {
            ab.getSkills().forEach((k, v) -> {
                if (k != null && v != null) {
                    skills.add(new SkillEntryView(k, v));
                }
            });
        }
        List<SelfEfficacyEntryView> se = new ArrayList<>();
        if (ab.getSelfEfficacy() != null) {
            ab.getSelfEfficacy().forEach((k, v) -> {
                if (k != null && v != null) {
                    se.add(new SelfEfficacyEntryView(k, v));
                }
            });
        }
        return new AbilityView(skills, se, ab.getSelfComment());
    }

    @Override
    public int applySelfEfficacy(long characterId, List<SelfEfficacyEntryView> updates,
                                 String selfComment, String source) {
        String json = personaService.latestPersonaJson(characterId).orElse(null);
        if (json == null || json.isBlank()) {
            return 0;
        }
        PersonaProfile profile = PersonaJson.readQuietly(json);
        if (profile == null || profile.getDims() == null) {
            return 0;
        }
        PersonaDims.Ability ability = profile.getDims().getAbility();
        boolean created = false;
        if (ability == null) {
            ability = new PersonaDims.Ability();
            profile.getDims().setAbility(ability);
            created = true;
        }
        if (updates != null) {
            for (SelfEfficacyEntryView e : updates) {
                if (e != null && e.domain() != null) {
                    ability.getSelfEfficacy().put(e.domain(), e.value());
                }
            }
        }
        if (selfComment != null && !selfComment.isBlank()) {
            ability.setSelfComment(selfComment);
        }
        int version = personaService.savePersona(characterId, profile, source);
        if (version <= 0 && created) {
            // 写回失败时不留下「已经建了空 ability」的错觉（profile 是本地副本，无需回滚实体）
            return 0;
        }
        return version;
    }

    @Override
    public String renderFull(long characterId) {
        String text = personaService.renderFull(characterId);
        return text == null ? "" : text;
    }

    @Override
    public String renderFullOf(String personaJson, long characterId) {
        if (personaJson == null || personaJson.isBlank()) {
            return "";
        }
        String text = personaService.renderFullOf(personaJson, characterId);
        return text == null ? "" : text;
    }

    @Override
    public PersonaMetaView metaOf(String personaJson) {
        PersonaProfile profile = PersonaJson.readQuietly(personaJson);
        if (profile == null) {
            return new PersonaMetaView(null, null);
        }
        return new PersonaMetaView(profile.getPersonaVersion(), profile.getGeneratedBy());
    }

    @Override
    public boolean hasAnyDimContent(String personaJson) {
        PersonaProfile profile = PersonaJson.readQuietly(personaJson);
        if (profile == null || profile.getDims() == null) {
            return false;
        }
        for (String dim : PersonaSchema.ALL_DIMS) {
            Object value = profile.getDims().byKey(dim);
            if (value != null && nodeHasContent(toNode(value))) {
                return true;
            }
        }
        return false;
    }

    @Override
    public PersonaBootstrapView bootstrap(long projectId, long characterId, String anchorText, boolean force) {
        PersonaBootstrapService service = bootstrapProvider.getIfAvailable();
        if (service == null) {
            return PersonaBootstrapView.skipped();
        }
        PersonaProfile profile = service.bootstrap(projectId, characterId, anchorText, force);
        return summarize(profile);
    }

    @Override
    public PersonaBootstrapView completeMissingDims(long projectId, long characterId) {
        PersonaBootstrapService service = bootstrapProvider.getIfAvailable();
        if (service == null) {
            return PersonaBootstrapView.skipped();
        }
        PersonaProfile profile = service.completeMissingDims(projectId, characterId);
        return summarize(profile);
    }

    @Override
    public PersonaBootstrapView completeDims(long projectId, long characterId, List<String> dims) {
        PersonaBootstrapService service = bootstrapProvider.getIfAvailable();
        if (service == null) {
            return PersonaBootstrapView.skipped();
        }
        PersonaProfile profile = service.completeDims(projectId, characterId, dims);
        return summarize(profile);
    }

    @Override
    public int savePersona(long characterId, String personaJson, String source,
                           String generatedBy, String generatedScene) {
        PersonaProfile profile = PersonaJson.readQuietly(personaJson);
        if (profile == null) {
            return 0;
        }
        if (generatedBy != null) {
            profile.setGeneratedBy(generatedBy);
        }
        if (generatedScene != null) {
            profile.setGeneratedScene(generatedScene);
        }
        return personaService.savePersona(characterId, profile, source);
    }

    @Override
    public PersonaValidationView validate(String personaJson) {
        PersonaProfile profile = PersonaJson.readQuietly(personaJson);
        if (profile == null) {
            return PersonaValidationView.unparseable();
        }
        PersonaSchemaValidator validator = validatorProvider.getIfAvailable();
        if (validator == null) {
            // 校验器缺席（裁剪装配）→ 只保证「可解析」，不阻断编辑链路
            return new PersonaValidationView(true, true, List.of(), List.of(), 0, 0.0, "未装配校验器，仅解析通过");
        }
        PersonaValidationResult result = validator.validate(profile, null);
        List<String> errors = result.getErrors() == null ? List.of() : List.copyOf(result.getErrors());
        List<String> warnings = result.getWarnings() == null ? List.of() : List.copyOf(result.getWarnings());
        return new PersonaValidationView(true, result.isValid(), errors, warnings,
                result.getCoveredDimCount(), result.getCoverageRatio(), result.summary());
    }

    @Override
    public List<PersonaRevisionView> revisionsOf(long characterId) {
        PersonaRevisionService service = revisionProvider.getIfAvailable();
        if (service == null) {
            return List.of();
        }
        List<ActorProfileRevision> rows = service.listVersions(characterId);
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<PersonaRevisionView> out = new ArrayList<>(rows.size());
        for (ActorProfileRevision row : rows) {
            out.add(toView(row));
        }
        return out;
    }

    @Override
    public PersonaRevisionView revisionOf(long characterId, int version) {
        PersonaRevisionService service = revisionProvider.getIfAvailable();
        if (service == null) {
            return null;
        }
        return toView(service.findVersion(characterId, version));
    }

    @Override
    public PersonaBriefView personaBrief(Long characterId) {
        if (characterId == null) {
            return null;
        }
        Optional<String> card = personaService.latestPersonaJson(characterId);
        if (card == null || card.isEmpty() || card.get() == null || card.get().isBlank()) {
            return null;
        }
        try {
            JsonNode p = PersonaJson.mapper().readTree(card.get());
            return new PersonaBriefView(
                    PersonaBits.textOr(p, "无头衔", "dims", "identity", "identity_title"),
                    PersonaBits.textOr(p, "未知", "dims", "identity", "social_class"),
                    PersonaBits.texts(p, "dims", "personality", "traits_summary"),
                    PersonaBits.texts(p, "dims", "values", "life_goals"),
                    PersonaBits.textOr(p, "自然", "dims", "voice", "register"));
        } catch (Exception e) {
            // 档案不可解析 → 视为「无档案」，与 legacy 的 catch 后落到「档案：detail」同口径
            log.warn("[人设卡] 档案解析失败（视为无档案）: character={} : {}", characterId, e.getMessage());
            return null;
        }
    }

    @Override
    public PhysioDimsView physioDimsOf(String physioJson) {
        // 键名映射只住在 PersonaPhysioViews（growth 内），适配器不复制第二份
        return PersonaPhysioViews.ofJson(physioJson);
    }

    /** 建档结果归一：null → skipped。 */
    private static PersonaBootstrapView summarize(PersonaProfile profile) {
        if (profile == null) {
            return PersonaBootstrapView.skipped();
        }
        return new PersonaBootstrapView(true, profile.getPersonaVersion());
    }

    /** 快照 → 视图；空行返回 null。 */
    private static PersonaRevisionView toView(ActorProfileRevision row) {
        if (row == null) {
            return null;
        }
        return new PersonaRevisionView(row.getPersonaVersion(), row.getPersonaJson(), row.getSource(),
                row.getGeneratedBy(), row.getCreatedAt());
    }

    /** 任意维度值 → JSON 树（不可序列化返回 null，按「无内容」处理）。 */
    private static JsonNode toNode(Object value) {
        try {
            return PersonaJson.mapper().readTree(PersonaJson.mapper().writeValueAsString(value));
        } catch (Exception e) {
            return null;
        }
    }

    /** JSON 节点是否有内容（文本非空 / 对象有任一非空字段 / 数组非空 / 数值与布尔恒有内容）。 */
    private static boolean nodeHasContent(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return false;
        }
        if (node.isString()) {
            return !node.asText().isBlank();
        }
        if (node.isArray()) {
            for (JsonNode child : node) {
                if (nodeHasContent(child)) {
                    return true;
                }
            }
            return false;
        }
        if (node.isObject()) {
            for (var it = node.properties().iterator(); it.hasNext(); ) {
                if (nodeHasContent(it.next().getValue())) {
                    return true;
                }
            }
            return false;
        }
        return true;
    }
}
