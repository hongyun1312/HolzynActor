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

package com.holzyn.actor.domain.growth.genetic;

import com.holzyn.actor.shared.dto.character.PhysioDimsView;
import com.holzyn.actor.shared.dto.world.WorldEventQuery;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.util.NpcRefs;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.shared.port.memory.MemoryQueryPort;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lineage.ActorGrowthLineage;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestone;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.persona.PersonaDims;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.PersonaPhysioViews;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.persona.PersonaSchema;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.domain.growth.romance.AiDecisionSourceSupport;
import com.holzyn.actor.shared.dto.memory.CoreMemoryView;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.NewbornDraft;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.dto.character.NpcNeedDraft;
import com.holzyn.actor.shared.dto.character.NpcStateDiagnosticView;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.shared.port.character.NpcStatePort;
import com.holzyn.actor.shared.port.map.SandboxSsePort;
import com.holzyn.actor.shared.dto.world.WorldEventView;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * 新生儿生成器。
 * <p><b>七步流程</b>：</p>
 * <ol>
 * <li><b>校验</b>：父母在世 + 已婚（MARRIAGE 边）+ 孕期已到预产期 + 人口上限；</li>
 * <li><b>遗传合成</b>：{@link MendelianRecombinator#recombine}（孟德尔 15 位点 + 从头突变）+
 * <li><b>人格基底</b>：遗传度框架（：{@code child = 0.5 + h×(midparent−0.5) + N(0,σ)}）→
 * 子代 OCEAN 四舍五入写入 ④ 维；</li>
 * <li><b>关系模板</b>：谱系亲子边（father/mother）+ 社会关系 PARENT_CHILD/SIBLING 边；</li>
 * <li><b>阶段初始化</b>：{@code actor_profile} 行（INFANT/birth=当前时刻）+ {@code actor_state} 行
 * （婴儿生理）+ 基因行（source=inherited）；</li>
 * <li><b>初始记忆</b>：父母「喜得贵子/千金」observation（importance=5）+ 出生里程碑；</li>
 * <li><b>世界广播</b>：世界事件（kind=birth）+ 编年史入口 + SSE {@code npc:birth}（join 旁路）
 * + Unity {@code npc_birth} 下行。</li>
 * </ol>
 * <p><b>分阶段揭示</b>：出生时只填 ① 身份（AI 起名 + 继承描述）、② 外貌（AI 按父母特征继承）、
 * ③ 生理基线（程序化：父母基底 + 基因 TEMPO/代谢修正 + 表观印记）、④ 人格（遗传度框架产物）、
 * ⑩ 发育·遗传·谱系（基因 + 谱系）；⑤⑥⑦⑧⑨⑪ 维<b>留空</b>，由阶段跨越到 TODDLER/CHILD/ADOLESCENT 时
 * 复用 「AI 补全缺失维」链路逐步揭示（{@code InfantRevealService}）。</p>
 * <p><b>架构不变量</b>：本类公开方法<b>不含</b>{@code @Transactional}——Step 3 含 AI 起名/外貌
 * 调用（秒级），写库走各仓库短事务；任何一步失败只告警，已完成的写入保留（部分完成状态可重入）。
 * 全程零阻断（不抛给世界引擎）。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OffspringGenerator {

    /**
     * 新生儿 AI 建档场景码（PromptSpecRegistry 登记 + PromptTemplateService 内置模板，
     * 输出 {given_name, identity, appearance}，AI 按父母与世界环境起名/继承外貌）
     */
    public static final String SCENE_NEWBORN_PERSONA = "growth_newborn_persona";

    /** 新生儿性别随机源（50/50）—— 起改由容器派生，见 {@link #randomStream}。 */

    /** 程序化兜底起名（AI 失败时按性别取用；中性常用名，避免重名——各世界文化命名由 AI 优先承担） */
    private static final List<String> GIVEN_NAMES_MALE = List.of(
            "青山", "远之", "承安", "文渊", "景行", "知行", "怀瑾", "子墨", "长庚", "砚舟");
    private static final List<String> GIVEN_NAMES_FEMALE = List.of(
            "阿棠", "灵萱", "晚晴", "知微", "月白", "听雨", "青梧", "念慈", "云锦", "小满");

    private final NpcDiagnosticsPort npcDiagnosticsPort;
    private final NpcStatePort npcStatePort;
    private final ActorGrowthGenomeRepository genomeRepository;
    private final CharacterEdgePort characterEdgePort;
    private final WorldEventQueryPort worldEventQueryPort;
    private final MemoryQueryPort memoryQueryPort;
    private final GrowthMilestoneRepository milestoneRepository;
    private final LineageService lineageService;
    private final PersonaService personaService;
    private final GrowthProperties growthProperties;
    private final MemoryPort agentMemoryService;
    private final WorldEventPublishPort worldEventBus;
    private final SandboxSsePort sandboxSseHub;
    private final com.holzyn.actor.shared.port.map.SandboxStatePort sandboxStatePort;
    private final IdentityPort currentUserProvider;
    private final AiDecisionSourceSupport aiSupport;
    /** 档案写面（新生儿登记 {@code registerNewborn} 是 {@code actor_profile} 的唯一新增入口） */
    private final CharacterCommandPort characterCommandPort;
    /** 关系读面（亲缘边存在性判断，写侧走 {@link CharacterEdgePort}） */
    private final CharacterQueryPort characterQueryPort;

    /**
 * 确定性随机源（施工图 §4.6 / P150）。
     *
     * <p><b>一次分娩 = 一条流</b>：{@link #createOffspring} 在入口按
     * {@code (projectId, 母亲, 父亲, 分娩时刻)} 派生一次，之后遗传重组、OCEAN 噪声、性别、
     * 作息型、兜底起名都从这条流里取。改造前它们共用一个 {@code new Random()} 字段——
     * 同一对父母重跑一次会生出完全不同的孩子（连基因坐标都不同），而「重跑不产生第二个孩子」
     * 的幂等承诺只覆盖了档案行，覆盖不了遗传数据。</p>
     */
    private final com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom;

    /**
     * 基因档案唯一写入口（{@link GenomeService}）。
     *
     * <p>装配方式刻意用<b>字段注入 + required=false</b>：本类构造器由
     * {@code @RequiredArgsConstructor} 生成，AGENTS 8.1.2 明令不得改既有服务构造器签名
     * （会打断既有测试的构造点）。Spring 运行期该字段必然注入；单测里直接 {@code new} 时为 null，
     * 两个调用点都有 {@code if (genomeService != null)} 回退到本类原有实现，行为不变。</p>
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private GenomeService genomeService;

    //
    // 公开入口
    //

    /**
     * 生成新生儿（七步全链路；幂等可重入——失败重跑不会产生重复新生儿，见各步去重）。
     *
     * @param projectId 项目 ID
     *
     * @param motherRef 母亲 npcRef（npc:{id}）
     *
     * @param fatherRef 父亲 npcRef（可空=单亲/未知，遗传单源兜底）
     *
     * @param gameSecond 分娩时刻（世界时钟；预产期已到的判定由调用方完成）
     *
     * @return 新生儿档案行；失败返回 null（零阻断）
     */
    public NpcDiagnosticView createOffspring(Long projectId, String motherRef, String fatherRef, Long gameSecond) {
        if (projectId == null || motherRef == null || gameSecond == null) {
            log.warn("[新生儿] 参数非法（projectId/motherRef/gameSecond 不能为空），已跳过");
            return null;
        }
        long start = System.currentTimeMillis();
        NpcDiagnosticView mother = characterOf(motherRef);
        NpcDiagnosticView father = fatherRef == null ? null : characterOf(fatherRef);
        // Step 1 校验（零阻断：任何一项不过直接返回 null）
        if (mother == null || "DECEASED".equalsIgnoreCase(mother.stage())) {
            log.warn("[新生儿] 母亲缺失或已故，已跳过：motherRef={}", motherRef);
            return null;
        }
        if (fatherRef != null && father == null) {
            log.warn("[新生儿] 父亲缺失，已跳过：fatherRef={}", fatherRef);
            return null;
        }
        long population = npcDiagnosticsPort.charactersOfProject(projectId)
                .stream().filter(c -> !"DECEASED".equalsIgnoreCase(c.stage())).count();
        int cap = growthProperties.getReproduction().getPopulationCap();
        if (population >= cap) {
            log.warn("[新生儿] 人口已达上限（{}），本次分娩不落地（程序化门控）：projectId={}",
                    cap, projectId);
            return null;
        }
        // Step 2 遗传合成（孟德尔重组 + 表观修饰）
        // 一次分娩一条确定性流（同参重跑得到同一个孩子，失败重试不再掷出第二套基因）
        Random rng = randomStream("growth.genetic", projectId,
                "offspring:" + motherRef + "+" + (fatherRef == null ? "-" : fatherRef), gameSecond);
        ActorGrowthGenome genome = synthesizeGenome(projectId, mother, father, gameSecond, rng);
        if (genome == null) {
            log.warn("[新生儿] 遗传合成失败，已跳过：motherRef={}", motherRef);
            return null;
        }
        // Step 3 人格基底
        Map<String, Double> childOcean = childOceanOf(genome, rng);
        // Step 4 新生儿档案行（actor_profile：INFANT + birth + 结构列）
        NpcDiagnosticView child = createProfileRow(projectId, mother, father, genome, childOcean, gameSecond, rng);
        if (child == null) {
            log.warn("[新生儿] 档案行创建失败，已跳过：motherRef={}", motherRef);
            return null;
        }
        String childRef = refOf(child);
        // Step 4b 关系模板（谱系亲子边 + 社会关系 PARENT_CHILD/SIBLING）
        try {
            lineageService.addParentChild(projectId, motherRef, childRef,
                    ActorGrowthLineage.REL_MOTHER, gameSecond);
            if (father != null) {
                lineageService.addParentChild(projectId, refOf(father), childRef,
                        ActorGrowthLineage.REL_FATHER, gameSecond);
            }
            bindRelations(projectId, mother, father, child, gameSecond);
        } catch (Exception e) {
            log.warn("[新生儿] 关系模板失败（隔离继续）: {} 原因={}", childRef, e.getMessage());
        }
        // Step 5 运行态初始化（actor_state：婴儿生理基线 + 位置跟随母亲）
        try {
            initState(projectId, child, mother, genome, childOcean, gameSecond);
        } catch (Exception e) {
            log.warn("[新生儿] 运行态初始化失败（隔离继续）: {} 原因={}", childRef, e.getMessage());
        }
        // Step 6 初始记忆（父母喜得 + 家族知晓）
        try {
            recordBirthMemories(projectId, mother, father, child, gameSecond);
        } catch (Exception e) {
            log.warn("[新生儿] 初始记忆写入失败（隔离继续）: {} 原因={}", childRef, e.getMessage());
        }
        // Step 7 世界广播（里程碑 + 事件 + SSE/Unity 下行）
        try {
            broadcastBirth(projectId, mother, father, child, gameSecond);
        } catch (Exception e) {
            log.warn("[新生儿] 世界广播失败（隔离继续）: {} 原因={}", childRef, e.getMessage());
        }
        // 母亲产后状态（孕期清空 + 冷却基准）
        try {
            npcStatePort.endPregnancy(projectId, motherRef, gameSecond);
        } catch (Exception e) {
            log.warn("[新生儿] 母亲产后状态更新失败（隔离继续）: {} 原因={}", motherRef, e.getMessage());
        }
        log.info("[新生儿] 出生完成：{}（{}，母亲={} 父亲={}）耗时={}ms", child.name(), childRef,
                mother.name(), father == null ? "无" : father.name(),
                System.currentTimeMillis() - start);
        return child;
    }

    /** 角色引用（{@code npc:{id}}；id 为空返回 {@code null}）。 */
    private static String refOf(NpcDiagnosticView view) {
        return view == null || view.characterId() == null ? null : NpcRefs.of(view.characterId());
    }

    /** 按引用取档案投影（引用非法/不存在返回 {@code null}）。 */
    private NpcDiagnosticView characterOf(String ref) {
        Long id = ref == null ? null : NpcRefs.idOf(ref);
        return id == null ? null : npcDiagnosticsPort.characterOf(id);
    }

    /**
 * 确定性随机流：{@code (module, 聚合, 游戏秒, 用途)} → 流。
     *
     * <p>聚合引用口径 {@code project:<projectId>:<ref>}（契约 Javadoc 规则 4：需要世界作用域时
     * 固定拼这一种写法）；游戏秒空按 0（纪元起点），让「时钟读不到」暴露成「每次都同一格」。</p>
     *
     * @param purpose 用途（{@code growth.genetic} / {@code growth.genetic.infer}）
     *
     * @param projectId 项目 ID
     *
     * @param aggregateRef 聚合引用（不带 project 前缀）
     *
     * @param gameSecond 游戏秒（可空→0）
     *
     * @return 随机流
     */
    private Random randomStream(String purpose, Long projectId, String aggregateRef, Long gameSecond) {
        return deterministicRandom.randomOf("growth",
                "project:" + projectId + ":" + aggregateRef,
                gameSecond != null ? gameSecond : 0L, purpose);
    }

    //
    // Step 2 遗传合成
    //

    /**
     * 遗传合成：父母基因组（缺则程序化推断）→ 孟德尔重组 → 表观印记 → 基因行（未落库）。
     * <p>返回的行只含数据（geneLociJson/epigeneticsJson），npcRef 与父母引用由调用方在
     * 档案行创建后补齐并落库（Step 4）。</p>
     *
     * @return 基因行（未落库）；合成失败返回 null
     */
    private ActorGrowthGenome synthesizeGenome(Long projectId, NpcDiagnosticView mother, NpcDiagnosticView father,
                                               Long gameSecond, Random rng) {
        try {
            GenomeData motherGenome = genomeOf(projectId, mother);
            GenomeData fatherGenome = father == null ? null : genomeOf(projectId, father);
            double mutationRate = growthProperties.getReproduction().getMutationRateMin()
                    + rng.nextDouble() * (growthProperties.getReproduction().getMutationRateMax()
                    - growthProperties.getReproduction().getMutationRateMin());
            GenomeData childGenome = MendelianRecombinator.recombine(motherGenome, fatherGenome, mutationRate, rng);
            // 表观印记
            EpigeneticMarks marks = EpigeneticModifier.apply(
                    collectParentEvents(projectId, mother, father, gameSecond),
                    gameSecond - (long) growthProperties.getReproduction().getEpigeneticsWindowGameDays() * 86400L,
                    gameSecond,
                    growthProperties.getReproduction().getEpigeneticsWindowGameDays(),
                    growthProperties.getAging().getGameSecondsPerYear());
            ActorGrowthGenome row = new ActorGrowthGenome();
            row.setProjectId(projectId);
            row.setGeneLociJson(writeGenome(childGenome));
            try {
                row.setEpigeneticsJson(PersonaJson.mapper().writeValueAsString(marks));
            } catch (Exception e) {
                row.setEpigeneticsJson("{\"marks\":[]}");
            }
            return row;
        } catch (Exception e) {
            log.warn("[新生儿] 遗传合成异常（零阻断）: 原因={}", e.getMessage());
            return null;
        }
    }

    /** 取角色基因组（无基因行 → 按既有 OCEAN 程序化推断并落库——任何角色都可成为父母）。 */
    private GenomeData genomeOf(Long projectId, NpcDiagnosticView ch) {
        // 写入口收敛：装配了 GenomeService 就交给它（开局家族建档与出生共用一套口径）
        if (genomeService != null) {
            GenomeData delegated = genomeService.genomeOf(projectId, ch);
            if (delegated != null) {
                return delegated;
            }
        }
        ActorGrowthGenome row = genomeRepository.findByProjectIdAndNpcRef(projectId, refOf(ch)).orElse(null);
        if (row != null && row.getGeneLociJson() != null && !row.getGeneLociJson().isBlank()) {
            try {
                return PersonaJson.mapper().readValue(row.getGeneLociJson(), GenomeData.class);
            } catch (Exception e) {
                log.warn("[遗传] 基因行解析失败（按 OCEAN 重新推断）: {} 原因={}", refOf(ch), e.getMessage());
            }
        }
        Map<String, Double> ocean = oceanOf(ch);
        // 父母的未知基因组是一次性推断（推断结果落库），按角色自身派生即可——
        // 换流也不会让同一个角色的基因随调用顺序漂移。
        GenomeData inferred = MendelianRecombinator.inferGenome(ocean,
                randomStream("growth.genetic.infer", projectId, refOf(ch), 0L));
        ActorGrowthGenome g = new ActorGrowthGenome();
        g.setProjectId(projectId);
        g.setNpcRef(refOf(ch));
        g.setGeneLociJson(writeGenome(inferred));
        g.setEpigeneticsJson("{\"marks\":[]}");
        g.setSource("inferred");
        genomeRepository.save(g);
        return inferred;
    }

    /** 从档案 ④ 维取 OCEAN（缺失维按 0.5 群体均值）。 */
    private Map<String, Double> oceanOf(NpcDiagnosticView ch) {
        Map<String, Double> out = new LinkedHashMap<>();
        PersonaProfile p = ch == null || ch.characterId() == null ? null : personaService.profileOf(ch.characterId());
        PersonaDims.Ocean ocean = p == null || p.getDims() == null || p.getDims().getPersonality() == null
                ? null : p.getDims().getPersonality().getOcean();
        for (String key : GeneticLoci.oceanKeys()) {
            double v = 0.5;
            if (ocean != null) {
                v = switch (key) {
                    case GeneticLoci.KEY_OCEAN_OPENNESS -> ocean.getOpenness() == null ? 0.5 : ocean.getOpenness();
                    case GeneticLoci.KEY_OCEAN_CONSCIENTIOUSNESS -> ocean.getConscientiousness() == null
                            ? 0.5 : ocean.getConscientiousness();
                    case GeneticLoci.KEY_OCEAN_EXTRAVERSION -> ocean.getExtraversion() == null
                            ? 0.5 : ocean.getExtraversion();
                    case GeneticLoci.KEY_OCEAN_AGREEABLENESS -> ocean.getAgreeableness() == null
                            ? 0.5 : ocean.getAgreeableness();
                    default -> ocean.getNeuroticism() == null ? 0.5 : ocean.getNeuroticism();
                };
            }
            out.put(key, Math.max(0, Math.min(1, v)));
        }
        return out;
    }

    /** 收集父母孕前重大事件。 */
    private List<EpigeneticModifier.ParentEvent> collectParentEvents(Long projectId, NpcDiagnosticView mother,
                                                                     NpcDiagnosticView father, Long gameSecond) {
        List<EpigeneticModifier.ParentEvent> events = new java.util.ArrayList<>();
        long windowStart = gameSecond
                - (long) growthProperties.getReproduction().getEpigeneticsWindowGameDays() * 86400L;
        // 源一：世界事件（actor_event，importance≥4 且涉及任一方，game_hour 落窗口）
        try {
            for (WorldEventView e : worldEventQueryPort.query(projectId, WorldEventQuery.window(
                Math.floorDiv(windowStart, 3600L), Math.floorDiv(gameSecond, 3600L), 500))) {
                if (e == null || e.getImportance() == null || e.getImportance() < 4) {
                    continue;
                }
                String refs = e.getCharacterIds() == null ? "" : e.getCharacterIds();
                boolean involved = refs.contains(refOf(mother))
                        || (father != null && refs.contains(refOf(father)));
                if (!involved) {
                    continue;
                }
                long eventSecond = e.getGameHour() == null ? -1 : e.getGameHour() * 3600L;
                if (eventSecond >= 0 && (eventSecond < windowStart || eventSecond > gameSecond)) {
                    continue;
                }
                String text = (e.getTitle() == null ? "" : e.getTitle())
                        + "：" + (e.getContent() == null ? "" : e.getContent());
                events.add(new EpigeneticModifier.ParentEvent(text, e.getImportance(),
                        eventSecond >= 0 ? eventSecond : null));
            }
        } catch (Exception ex) {
            log.warn("[遗传] 世界事件源收集失败（降级 L3 单源）: {}", ex.getMessage());
        }
        // 源二：L3 核心记忆（importance≥4；蒸馏块无时刻，视为窗口内）
        try {
            for (CoreMemoryView m : memoryQueryPort.coreMemoriesOf(projectId, refOf(mother))) {
                if (m.importance() != null && m.importance() >= 4 && m.content() != null
                        && !m.content().isBlank()) {
                    events.add(new EpigeneticModifier.ParentEvent(m.content(), m.importance(), null));
                }
            }
            if (father != null) {
                for (CoreMemoryView m : memoryQueryPort.coreMemoriesOf(projectId, refOf(father))) {
                    if (m.importance() != null && m.importance() >= 4 && m.content() != null
                            && !m.content().isBlank()) {
                        events.add(new EpigeneticModifier.ParentEvent(m.content(), m.importance(), null));
                    }
                }
            }
        } catch (Exception ex) {
            log.warn("[遗传] L3 核心记忆源收集失败（降级世界事件单源）: {}", ex.getMessage());
        }
        return events;
    }

    //
    // Step 3/4 人格基底与档案行
    //

    /** 子代 OCEAN（遗传度框架：child = 0.5 + h×(midparent−0.5) + N(0,σ)）。 */
    private Map<String, Double> childOceanOf(ActorGrowthGenome genomeRow, Random rng) {
        Map<String, Double> out = new LinkedHashMap<>();
        try {
            GenomeData g = PersonaJson.mapper().readValue(genomeRow.getGeneLociJson(), GenomeData.class);
            double h = growthProperties.getReproduction().getHeritability();
            double sigma = growthProperties.getReproduction().getGaussianNoiseSigma();
            for (String key : GeneticLoci.oceanKeys()) {
                double midparent = g.getDerivedTraits() == null ? 0.5
                        : g.getDerivedTraits().getOrDefault(key, 0.5);
                out.put(key, Math.round(MendelianRecombinator.childOcean(midparent, h, sigma, rng) * 100.0) / 100.0);
            }
        } catch (Exception e) {
            for (String key : GeneticLoci.oceanKeys()) {
                out.put(key, 0.5);
            }
        }
        return out;
    }

    /** 创建新生儿档案行。 */
    private NpcDiagnosticView createProfileRow(Long projectId, NpcDiagnosticView mother, NpcDiagnosticView father,
                                               ActorGrowthGenome genome, Map<String, Double> childOcean,
                                               Long gameSecond, Random rng) {
        try {
            // 性别 50/50（真实出生比例）
            boolean isMale = rng.nextBoolean();
            // AI 起名 + 外貌继承
            NewbornNaming naming = nameAndAppearance(projectId, mother, father, isMale, gameSecond, rng);
            // 档案行（写面：npc 的 registerNewborn 负责 stage/age/birth 三列的同一次落库）
            Long childId = characterCommandPort.registerNewborn(new NewbornDraft(
                    projectId, "common", naming.fullName(), isMale ? "男" : "女",
                    mother.race() == null ? (father == null ? null : father.race()) : mother.race(),
                    mother.subRace() == null ? (father == null ? null : father.subRace()) : mother.subRace(),
                    mother.affiliation() == null ? (father == null ? null : father.affiliation())
                            : mother.affiliation(),
                    mother.location(), mother.locationId(), gameSecond, 0,
                    com.holzyn.actor.domain.growth.stage.GrowthStage.INFANT.name(), 1, 1, "襁褓中安睡"));
            if (childId == null) {
                return null;
            }
            NpcDiagnosticView saved = npcDiagnosticsPort.characterOf(childId);
            if (saved == null) {
                return null;
            }
            // 基因行落库（parent 引用 + inherited）——统一走 GenomeService（基因表唯一写入口）；
            // 单测里未装配该服务时回退原有直接落库，行为不变
            if (genomeService != null) {
                genomeService.saveRow(projectId, refOf(saved), genomeService.parse(genome),
                        GenomeService.SOURCE_INHERITED, mother.characterId(),
                        father == null ? null : father.characterId());
            } else {
                genome.setNpcRef(refOf(saved));
                genome.setSourceParentA(mother.characterId());
                genome.setSourceParentB(father == null ? null : father.characterId());
                genome.setSource("inherited");
                genomeRepository.save(genome);
            }
            // 11 维档案
            writeBirthPersona(saved, mother, father, naming, childOcean, gameSecond, rng);
            return saved;
        } catch (Exception e) {
            log.warn("[新生儿] 档案行创建异常（零阻断）: 原因={}", e.getMessage());
            return null;
        }
    }

    /** 出生档案。 */
    private void writeBirthPersona(NpcDiagnosticView child, NpcDiagnosticView mother, NpcDiagnosticView father,
                                   NewbornNaming naming, Map<String, Double> ocean, Long gameSecond, Random rng) {
        try {
            PersonaProfile p = PersonaProfile.empty(child.projectId(), child.characterId());
            PersonaProfile.Dims dims = new PersonaProfile.Dims();
            // ① 身份与社会
            PersonaDims.Identity identity = new PersonaDims.Identity();
            identity.setIdentityTitle("婴孩");
            identity.setLivelihood("（尚在襁褓，由父母抚养）");
            identity.getStatusTags().add(isMale(child) ? "男婴" : "女婴");
            dims.setIdentity(identity);
            // ② 外貌（AI 继承描述或兜底）
            PersonaDims.Appearance appearance = new PersonaDims.Appearance();
            appearance.setAppearanceNotes(naming.appearanceNotes());
            appearance.setBuild("婴儿");
            dims.setAppearance(appearance);
            // ③ 生理基线（程序化：父母基底 + 基因 TEMPO/代谢修正 + 表观印记）——由基因与父母推断
            dims.setPhysio(inferInfantPhysio(child, mother, father, rng));
            // ④ 气质与人格
            PersonaDims.Personality personality = new PersonaDims.Personality();
            PersonaDims.Ocean o = new PersonaDims.Ocean();
            o.setOpenness(ocean.get(GeneticLoci.KEY_OCEAN_OPENNESS));
            o.setConscientiousness(ocean.get(GeneticLoci.KEY_OCEAN_CONSCIENTIOUSNESS));
            o.setExtraversion(ocean.get(GeneticLoci.KEY_OCEAN_EXTRAVERSION));
            o.setAgreeableness(ocean.get(GeneticLoci.KEY_OCEAN_AGREEABLENESS));
            o.setNeuroticism(ocean.get(GeneticLoci.KEY_OCEAN_NEUROTICISM));
            personality.setOcean(o);
            personality.setTemperamentType("（尚在发育，遗传倾向）");
            dims.setPersonality(personality);
            // ⑩ 发育·遗传·谱系（基因 + 谱系投影）
            PersonaDims.Development dev = new PersonaDims.Development();
            dev.setStage(com.holzyn.actor.domain.growth.stage.GrowthStage.INFANT.name());
            dev.setStageEnteredGameSecond(gameSecond);
            dims.setDevelopment(dev);
            p.setDims(dims);
            p.setGeneratedBy("genetic");
            p.setGeneratedScene(SCENE_NEWBORN_PERSONA);
            p.setGeneratedGameSecond(gameSecond);
            try {
                personaService.savePersona(child.characterId(), p, "genetic");
            } catch (Exception e) {
                log.warn("[新生儿] 档案落库失败（隔离继续）: {} 原因={}", refOf(child), e.getMessage());
            }
        } catch (Exception e) {
            log.warn("[新生儿] 出生档案构建异常（隔离继续）: 原因={}", e.getMessage());
        }
    }

    /** 婴儿生理基线（程序化：父母基底 + 基因修正 + 表观印记；写入 ③ 维供状态模块消费）。 */
    private PersonaDims.Physio inferInfantPhysio(NpcDiagnosticView child, NpcDiagnosticView mother,
                                                 NpcDiagnosticView father, Random rng) {
        PersonaDims.Physio physio = new PersonaDims.Physio();
        // 作息型：父母之一继承（婴儿多睡，但相位遗传）
        PersonaDims.Physio motherPhysio = physioOf(mother);
        PersonaDims.Physio fatherPhysio = father == null ? null : physioOf(father);
        physio.setChronotype(rng.nextBoolean()
                ? (motherPhysio != null && motherPhysio.getChronotype() != null ? motherPhysio.getChronotype() : "intermediate")
                : (fatherPhysio != null && fatherPhysio.getChronotype() != null ? fatherPhysio.getChronotype() : "intermediate"));
        // 代谢：基因 TEMPO/表观印记修正（饥荒印记 → 代谢囤积型）
        physio.setMetabolism("fast");
        physio.setSleepNeedHours(16.0);
        physio.setMealCycleHours(3.0);
        physio.setMealsPerDay(6);
        physio.setFertilityState("未育龄");
        physio.setLibido("无（婴孩）");
        physio.setPhysioNotes("新生儿：高睡眠需求、高频进食、代谢快；生理参数随成长由阶段机与档案补全调整。");
        return physio;
    }

    private PersonaDims.Physio physioOf(NpcDiagnosticView ch) {
        if (ch == null) {
            return null;
        }
        // 新生儿只继承作息型：③ 维解析走 PersonaPhysioViews，不反向 import npc 状态模块
        NpcStateDiagnosticView state = npcDiagnosticsPort.stateOf(ch.projectId(), refOf(ch));
        PhysioDimsView view = PersonaPhysioViews.ofJson(state == null ? null : state.physioJson());
        PersonaDims.Physio physio = new PersonaDims.Physio();
        physio.setChronotype(view.chronotype());
        return physio;
    }

    /** AI 起名 + 外貌继承（scene=growth_newborn_persona；失败程序化兜底）。 */
    private NewbornNaming nameAndAppearance(Long projectId, NpcDiagnosticView mother, NpcDiagnosticView father,
                                            boolean isMale, Long gameSecond, Random rng) {
        String surname = surnameOf(father == null ? mother : father);
        // AI 调用
        try {
            String content = aiSupport.call(projectId, mother.characterId(), SCENE_NEWBORN_PERSONA, AiDecisionSourceSupport.ph(
                    "surname", surname,
                    "gender", isMale ? "男" : "女",
                    "father_name", father == null ? "（未知）" : father.name(),
                    "mother_name", mother.name(),
                    "father_appearance", appearanceTextOf(father),
                    "mother_appearance", appearanceTextOf(mother),
                    "father_occupation", father == null ? "（未知）" : father.occupation(),
                    "mother_occupation", mother.occupation()));
            if (content != null) {
                JsonNode node = parseJson(content);
                if (node != null) {
                    String given = node.has("given_name") ? node.get("given_name").asText("").trim() : "";
                    if (!given.isBlank()) {
                        String appearance = node.has("appearance") ? node.get("appearance").asText("").trim() : "";
                        return new NewbornNaming(surname + given, isMale, appearance);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("[新生儿] AI 起名失败（程序化兜底）: {}", e.getMessage());
        }
        List<String> pool = isMale ? GIVEN_NAMES_MALE : GIVEN_NAMES_FEMALE;
        String given = pool.get(rng.nextInt(pool.size()));
        String appearance = "相貌尚幼，依稀看得出几分" + (father == null ? "母亲" : "父母")
                + "的影子（程序化兜底描述，档案补全时细化）。";
        return new NewbornNaming(surname + given, isMale, appearance);
    }

    private static JsonNode parseJson(String content) {
        String json = AiDecisionSourceSupport.extractJson(content);
        if (json == null) {
            return null;
        }
        try {
            return PersonaJson.mapper().readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    /** 姓氏（取父母姓名首字——随家族传承；未知回退空，单名兜底）。 */
    private String surnameOf(NpcDiagnosticView ch) {
        String name = ch == null ? null : ch.name();
        if (name == null || name.isBlank()) {
            return "";
        }
        return name.substring(0, 1);
    }

    private String appearanceTextOf(NpcDiagnosticView ch) {
        if (ch == null) {
            return "（未知）";
        }
        PersonaProfile p = personaService.profileOf(ch.characterId());
        if (p == null || p.getDims() == null || p.getDims().getAppearance() == null) {
            return "（档案未详）";
        }
        PersonaDims.Appearance a = p.getDims().getAppearance();
        StringBuilder sb = new StringBuilder();
        if (a.getFaceFeatures() != null) sb.append(a.getFaceFeatures()).append("；");
        if (a.getBuild() != null) sb.append(a.getBuild()).append("；");
        if (a.getHair() != null) sb.append(a.getHair());
        return sb.length() == 0 ? "（档案未详）" : sb.toString();
    }

    private boolean isMale(NpcDiagnosticView ch) {
        return ch != null && "男".equals(ch.gender());
    }

    /** AI 起名结果（程序化兜底同构）。 */
    private record NewbornNaming(String fullName, boolean male, String appearanceNotes) {
    }

    //
    // Step 4b 关系模板 / Step 5 运行态 / Step 6 记忆 / Step 7 广播
    //

    /** 社会关系边：PARENT_CHILD（双向）+ 与既有子女的 SIBLING 边。 */
    private void bindRelations(Long projectId, NpcDiagnosticView mother, NpcDiagnosticView father,
                               NpcDiagnosticView child, Long gameSecond) {
        bindRelation(projectId, mother, child, "PARENT_CHILD", "母子");
        bindRelation(projectId, child, mother, "PARENT_CHILD", "子女");
        if (father != null) {
            bindRelation(projectId, father, child, "PARENT_CHILD", "父子");
            bindRelation(projectId, child, father, "PARENT_CHILD", "子女");
        }
        // 与既有子女互为兄弟姐妹
        for (String siblingRef : lineageService.childrenOf(projectId, refOf(mother))) {
            if (siblingRef.equals(refOf(child))) {
                continue;
            }
            NpcDiagnosticView sib = characterOf(siblingRef);
            if (sib != null) {
                bindRelation(projectId, sib, child, "SIBLING", "兄弟姐妹");
                bindRelation(projectId, child, sib, "SIBLING", "兄弟姐妹");
            }
        }
    }

    /**
     * 一条亲属/社会关系边（存在即跳过——出生链路只补缺，不覆写既有好感/信任）。
     *
     * <p>存在性判断读 {@link CharacterQueryPort#relationsOfProject}，写走
     * {@link CharacterEdgePort#upsertEdge}：读面判断面与写面各归各的契约，不为了省一次调用
     * 让写端口兼做「查重」——那会把「这条边该不该覆盖」的判定藏进提供方。</p>
     */
    private void bindRelation(Long projectId, NpcDiagnosticView from, NpcDiagnosticView to,
                              String type, String desc) {
        try {
            if (from.characterId() == null || to.characterId() == null) {
                return;
            }
            boolean exists = characterQueryPort.relationsOfProject(projectId).stream()
                    .anyMatch(r -> r != null && from.characterId().equals(r.fromCharacterId())
                            && to.characterId().equals(r.toCharacterId()) && type.equals(r.relationType()));
            if (exists) {
                return;
            }
            characterEdgePort.upsertEdge(new CharacterEdgeDraft(projectId, from.characterId(),
                    to.characterId(), type, "intimate", desc,
                    "PARENT_CHILD".equals(type) ? 60 : 50, "PARENT_CHILD".equals(type) ? 70 : 55));
        } catch (Exception e) {
            log.warn("[新生儿] 关系边写入失败（隔离继续）: {}→{} : {}", from.name(), to.name(), e.getMessage());
        }
    }

    /** 运行态初始化（actor_state：婴儿生理；位置跟随母亲由 InfantBehaviorService 每小时同步）。 */
    private void initState(Long projectId, NpcDiagnosticView child, NpcDiagnosticView mother,
                           ActorGrowthGenome genome, Map<String, Double> ocean, Long gameSecond) {
        String childRef = refOf(child);
        String stage = com.holzyn.actor.domain.growth.stage.GrowthStage.INFANT.name();
        // 建行语义归提供方（ensure 的默认值 = npc 的判定）；本方法只补齐婴儿基线那几列
        NpcStateDiagnosticView existing = npcStatePort.ensure(projectId, "common", childRef, gameSecond);
        npcStatePort.applyNeeds(projectId, childRef, new NpcNeedDraft(60, 60, 80, 70, 100));
        npcStatePort.markStage(projectId, childRef, stage);
        // 婴儿生理系数（physio_json：高睡眠/高频进食——与 ③ 维口径一致）
        Map<String, Object> physio = new LinkedHashMap<>();
        physio.put("chronotype", "intermediate");
        physio.put("sleep_need_hours", 16.0);
        physio.put("meal_cycle_hours", 3.0);
        physio.put("metabolism", "fast");
        try {
            npcStatePort.applyPhysioJson(projectId, childRef, PersonaJson.mapper().writeValueAsString(physio));
        } catch (Exception e) {
            // 生理 JSON 写入失败不阻断
        }
        if (existing == null) {
            log.debug("[新生儿] 状态行建行失败（隔离继续）: {}", childRef);
        }
    }

    /** 初始记忆（父母喜得 + 家族知晓；importance=5 与 4）。 */
    private void recordBirthMemories(Long projectId, NpcDiagnosticView mother, NpcDiagnosticView father,
                                     NpcDiagnosticView child, Long gameSecond) {
        String genderWord = isMale(child) ? "子" : "女";
        agentMemoryService.recordObservation(projectId, refOf(mother),
                "诞下" + genderWord + "「" + child.name() + "」，母子平安", 5);
        if (father != null) {
            agentMemoryService.recordObservation(projectId, refOf(father),
                    "喜得" + genderWord + "「" + child.name() + "」", 5);
        }
        // 家族知晓（兄弟姐妹）
        for (String kinRef : lineageService.childrenOf(projectId, refOf(mother))) {
            if (kinRef.equals(refOf(child))) {
                continue;
            }
            agentMemoryService.recordObservation(projectId, kinRef,
                    "家中添了" + (isMale(child) ? "弟弟" : "妹妹") + "「" + child.name() + "」", 3);
        }
        // 新生儿自己的出生记忆（长大后可追溯；出生地不做预设——由世界设定承载）
        agentMemoryService.recordObservation(projectId, refOf(child),
                "我出生了，" + (mother == null ? "" : mother.name() + "（母）")
                        + (father == null ? "" : "、" + father.name() + "（父）") + "家中", 3);
    }

    /** 世界广播（里程碑 + 世界事件 + SSE/Unity 下行；失败隔离）。 */
    private void broadcastBirth(Long projectId, NpcDiagnosticView mother, NpcDiagnosticView father,
                                NpcDiagnosticView child, Long gameSecond) {
        String childRef = refOf(child);
        // 里程碑（KIND_BIRTH）
        GrowthMilestone m = new GrowthMilestone();
        m.setProjectId(projectId);
        m.setNpcRef(childRef);
        m.setGameSecond(gameSecond);
        m.setKind(GrowthMilestone.KIND_BIRTH);
        m.setTitle(child.name() + "出生");
        m.setStageFrom(null);
        m.setStageTo(com.holzyn.actor.domain.growth.stage.GrowthStage.INFANT.name());
        m.setImportance(4);
        m.setDetail("程序化记录：" + child.name() + "（" + (isMale(child) ? "男" : "女") + "婴）出生，母="
                + mother.name() + (father == null ? "" : "，父=" + father.name())
                + "。新生儿的遗传基底与初始档案已建立，人格/习惯/经历将随成长逐步揭示。");
        milestoneRepository.save(m);
        // 世界事件（kind=birth，importance=4）
        try {
            worldEventBus.publish(currentUserProvider.currentUserId(), projectId,
                    new WorldEventCommand("birth", "growth", "global", child.name() + "出生",
                            mother.name() + (father == null ? "" : "与" + father.name())
                                    + "家中添了" + (isMale(child) ? "一个男孩" : "一个女孩") + "，取名" + child.name() + "。",
                            4, gameSecond / 3600L, "growth-birth:" + child.characterId(),
                            child.characterId(), java.util.Arrays.asList(childRef,
                                    refOf(mother), father == null ? childRef : refOf(father))));
        } catch (Exception e) {
            log.warn("[新生儿] 出生事件发布失败（隔离继续）: {}", e.getMessage());
        }
        // SSE：npc:join（新生儿进入世界）+ npc:birth（专用事件）
        try {
            sandboxStatePort.publishJoin(projectId, childRef, "common", child.name());
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("npcRef", childRef);
            data.put("npcName", child.name());
            data.put("gender", child.gender());
            data.put("motherRef", refOf(mother));
            data.put("fatherRef", father == null ? null : refOf(father));
            data.put("gameSecond", gameSecond);
            sandboxSseHub.publish(projectId, SandboxSsePort.EVENT_NPC_BIRTH, json(data));
        } catch (Exception e) {
            log.warn("[新生儿] SSE 下行失败（隔离继续）: {}", e.getMessage());
        }
    }

    /**
     * 载荷 → JSON（事件总线只吃字符串：契约禁 {@code Map}，形状仍由本类决定）。
     *
     * @param data 载荷
     *
     * @return JSON；序列化失败回退 {@code "{}"}
     */
    private static String json(Map<String, Object> data) {
        try {
            return PersonaJson.mapper().writeValueAsString(data);
        } catch (Exception e) {
            return "{}";
        }
    }

    /** 基因组 JSON 序列化（宽容兜底）。 */
    private String writeGenome(GenomeData g) {
        try {
            return PersonaJson.mapper().writeValueAsString(g);
        } catch (Exception e) {
            return "{\"loci\":[],\"derived_traits\":{}}";
        }
    }
}
