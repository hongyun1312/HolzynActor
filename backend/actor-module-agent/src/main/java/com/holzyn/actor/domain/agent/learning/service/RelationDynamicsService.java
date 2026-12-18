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

package com.holzyn.actor.domain.agent.learning.service;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.domain.agent.event.EventSpec;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.agent.context.AgentCallContext;
import com.holzyn.actor.shared.dto.character.CharacterEdgeDraft;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRefView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.util.NpcRefs;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import com.holzyn.actor.domain.agent.learning.LearningRelationEventSubscriber;
import com.holzyn.actor.domain.agent.learning.LearningService;

/**
 * Relationship and affinity evolution - the learning component's real implementation.
 *
 * <p>Interactions arrive from dialog, action and world events; each shift is shaped, clamped and
 * re-labelled by {@link #stateOf}, and a narrative event may follow. This service is the only
 * writer of the relation table, so the shaping rules apply to every source at once.</p>
 *
 * <p>What reaches the timeline is chosen by narrative value: tiers, conflicts and accumulated
 * magnitude. Small talk updates numbers and stays out of the event stream - see
 * {@link #recordRelationShift}, which allows one line per pair per day.</p>
 *
 * <p>Switch: {@code holzyn.actor.learning.relations.enabled} (default true).</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RelationDynamicsService {

    /** State machine threshold: affinity at or below this is hostile. */
    static final int HOSTILE_MAX = -60;
    /** Affinity at or below this is a rival (-60 to -30). */
    static final int RIVAL_MAX = -30;
    /** From this affinity up, a pair is at least an acquaintance. */
    static final int STRANGER_MIN = 15;
    /** Above this affinity, with enough trust, a pair counts as friends. */
    static final int FRIEND_MIN = 45;
    /** Trust a friendship needs. */
    static final int FRIEND_TRUST = 40;
    /** Above this affinity, with enough trust, a pair counts as intimate. */
    static final int INTIMATE_MIN = 70;
    /** Trust intimacy needs. */
    static final int INTIMATE_TRUST = 60;

    private final CharacterQueryPort characterQueryPort;
    private final CharacterEdgePort characterEdgePort;
    private final WorldEventBus worldEventBus;
    private final IdentityPort currentUserProvider;

    /**
     * World output language: the starting relation type is stored as display text, so an English
     * world must not get the Chinese default written into its relation rows.
     */
    private final com.holzyn.actor.shared.port.world.WorldSettingPort worldSettingPort;

    /**
     * Space re-evaluation hook, fired when the state machine relabels a relation.
     *
     * <p>Submitted asynchronously so a relation write never waits on a decision. Optional and
 * setter-injected to keep the constructor stable; contract type.</p>
     */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.agent.SpaceDecisionPort spaceDecisionPort;

    /** Master switch: when false, interactions update no numbers, manual CRUD still works. */
    @Value("${holzyn.actor.learning.relations.enabled:true}")
    private boolean relationsEnabled;

    /**
     * Accumulated change a pair needs before its creep is narrated (default 10).
     *
     * <p>Relation rows are a first-order counter (+1 per exchange) while the timeline is read by
     * people: at 8 a twelve-character world still emitted over a hundred rows a day and the feed
     * became a ledger. Numbers keep updating per exchange, only the narration waits.</p>
     */
    @Value("${holzyn.actor.learning.relations.event-min-delta:10}")
    private int eventMinDelta = 10;

    /**
     * Last game hour each pair was narrated in, keyed by the pair and not by the relation row.
     *
     * <p>Relations are stored per direction, so both rows of one pair reach this service with the
     * same numbers; a gate on the row would tell every line twice, once with the names swapped.</p>
     */
    private final Map<String, Long> lastNarratedHour = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Last game day each pair was narrated in, keyed like {@link #lastNarratedHour}.
     *
     * <p>Ordinary creep is worth one line a day: a pair that meets twenty times is still one
     * relationship changing, and every extra line is the same two names on the same day.</p>
     */
    private final Map<String, Long> lastNarratedDay = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * World clock, used only to bucket narration per game hour and per game day.
     *
     * <p>Optional and setter-injected: the service has other construction sites and must keep
     * working without a clock, and without one nothing is gated.</p>
     */
    private com.holzyn.actor.shared.kernel.SimClock simClock;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSimClock(com.holzyn.actor.shared.kernel.SimClock simClock) {
        this.simClock = simClock;
    }

    /**
     * Importance that makes a shift a turning point and bypasses the merge window.
     *
     * <p>A falling-out (4) or a major blow (5) must not be drowned by a few pleasantries, and a
     * tier change is the same kind of moment for the character living through it.</p>
     */
    private static final int MILESTONE_IMPORTANCE = 4;

    /**
     * Affinity ceiling when trust is zero.
     *
     * <p>Every point of trust lifts the ceiling (see {@link #affinityCeiling(int)}): liking alone
     * reaches 60, anything above it has to be earned by being trusted over time.</p>
     */
    private static final int AFFINITY_CAP_BASE = 60;

    /** How far full trust lifts the ceiling: trust 100 allows affinity 100. */
    private static final int AFFINITY_CAP_PER_TRUST_PCT = 40;

    /**
     * Largest delta the ceiling may absorb (3).
     *
     * <p>Everyday exchanges accumulate and must respect the ceiling; a -8 fallout or +8 rescue is
     * one real event, and eating it would mean the big thing happened but nothing moved.</p>
     */
    private static final int SOFT_CAP_DELTA_MAX = 3;

    /**
     * Pending narration buffer, keyed by world plus relation row.
     *
     * <p>Bounded by the relation table (two rows per pair), so it cannot grow while a world keeps
     * running; a bucket disappears as soon as it is flushed or dropped.</p>
     */
    private final Map<String, PendingRelationShift> pendingRelationShifts = new java.util.concurrent.ConcurrentHashMap<>();

    /** Conflict and broken-trust words: a hit flips the delta negative, see {@link #shapeShift}. */
    private static final List<String> CONFLICT_WORDS = List.of(
            "冲突", "争吵", "争执", "斥责", "责骂", "翻脸", "闹翻", "断交", "绝交", "失信", "背信",
            "赖账", "欺骗", "撒谎", "偷", "抢", "殴打", "打架", "动手", "羞辱", "冷落", "记恨",
            "结怨", "闹到", "不欢而散", "撕破脸", "挨骂", "被拒");

    /** Help and care words: a one-point delta is upgraded to two. */
    private static final List<String> CARE_WORDS = List.of(
            "帮助", "帮衬", "搭把手", "照看", "照顾", "探望", "安慰", "劝", "送", "赠", "借给",
            "分给", "教", "护", "救", "接济", "替", "陪同", "守", "让路", "相让");

    /** Life-changing words: one hit may move a pair by -8. */
    private static final List<String> MAJOR_WORDS = List.of(
            "绝交", "断交", "丧", "死", "病危", "救命", "成婚", "拜堂", "认亲", "弃", "卖身", "逐出");

    private static final ObjectMapper MAPPER = new ObjectMapper();

    /**
     * Result of shaping one shift: the deltas to apply, the importance to record, and a short
     * phrase naming the rule that fired (kept in the event payload for review).
     */
    public record RelationShift(int affinity, int trust, int importance, String salience) {
    }

    /**
     * Shapes a raw shift so a first-order counter reads as a relationship: saturation routes the
     * change to trust, a conflict word forces it negative (3/5/8 by importance), help turns ±1 into
     * ±2 and a life-changing word into ±6. Explicit magnitudes pass through untouched.
     *
     * <p>All sources share this one write entry point, so the constants live nowhere else.</p>
     */
    public static RelationShift shapeShift(int oldAffinity, int affinity, int trust, String reason) {
        String text = reason == null ? "" : reason;
        boolean major = containsAny(text, MAJOR_WORDS);
        boolean conflict = major || containsAny(text, CONFLICT_WORDS);
        boolean care = !conflict && containsAny(text, CARE_WORDS);
        int importance = major ? 5 : conflict ? 4 : care ? 3 : 2;
        // Saturation: at the top of the scale the change moves trust instead of repeating itself.
        if (oldAffinity >= 100 && affinity > 0) {
            int spill = Math.min(2, Math.max(1, affinity));
            return new RelationShift(0, trust + spill, 2, "好感打满→转信任");
        }
        if (oldAffinity <= -100 && affinity < 0) {
            int spill = Math.min(2, Math.max(1, -affinity));
            return new RelationShift(0, trust - spill, 4, "好感见底→转信任");
        }
        // Explicit magnitude: the caller already knows how big this is, pass it through.
        if (Math.abs(affinity) > 3) {
            return new RelationShift(affinity, trust, importance, "显式量级");
        }
        int sign = Integer.signum(affinity);
        if (sign == 0) {
            return new RelationShift(0, trust, importance, "中性互动");
        }
        // Negative channel: conflict always takes the delta down, even a positive one.
        if (conflict) {
            int mag = major ? 8 : importance >= 4 ? 5 : 3;
            return new RelationShift(-Math.max(Math.abs(affinity), mag), trust, importance,
                    major ? "重大冲突（-8）" : "冲突/失信（取负）");
        }
        // Salience: only ±1 is weighted; larger steps already came from a deliberate action.
        if (Math.abs(affinity) == 1) {
            if (care) {
                return new RelationShift(sign * 2, trust, importance, "互助/照拂（+1→±2）");
            }
            if (major) {
                return new RelationShift(sign * 6, trust, importance, "重大冲击（±6）");
            }
        }
        return new RelationShift(affinity, trust, importance, "常规");
    }

    /** Whether the text contains any trigger word; blank text or an empty list is never a hit. */
    private static boolean containsAny(String text, List<String> words) {
        if (text == null || text.isBlank() || words == null || words.isEmpty()) {
            return false;
        }
        for (String w : words) {
            if (w != null && !w.isEmpty() && text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Affinity ceiling for the current trust: 60 at trust 0, 100 at trust 100.
     *
     * <p>Without a ceiling the whole village became best friends within two days (208 of 572 pairs
     * sat at 100 while average trust was 35). Tying the cap to trust keeps "very close" reachable
     * but only once it has been earned.</p>
     */
    public static int affinityCeiling(int trust) {
        return AFFINITY_CAP_BASE + clamp(trust, 0, 100) * AFFINITY_CAP_PER_TRUST_PCT / 100;
    }

    /**
     * Applies one shift end to end: resolve endpoints, create or find the row, clamp, relabel and
     * publish. A zero delta only refreshes the last-interaction time.
     */
    @Transactional
    public void updateRelation(Long projectId, String fromRef, String toRef, int delta, String reason) {
        // Trust follows affinity at half speed, which keeps it from saturating or collapsing early.
        updateRelation(projectId, fromRef, toRef, delta, delta / 2, reason);
    }

    /**
     * Applies separate affinity and trust deltas, still through the one write path.
     */
    @Transactional
    public void updateRelation(Long projectId, String fromRef, String toRef,
                               int affinityDelta, int trustDelta, String reason) {
        if (!relationsEnabled || projectId == null) {
            return;
        }
        String from = trimRef(fromRef);
        String to = trimRef(toRef);
        if (from == null || to == null || from.equals(to)) {
            return;
        }
        Endpoint fromEp = resolveEndpoint(projectId, from);
        Endpoint toEp = resolveEndpoint(projectId, to);
        if (fromEp == null || toEp == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        CharacterRelationView rel = findRelation(projectId, fromEp, toEp);
        if (affinityDelta == 0 && trustDelta == 0) {
            // Neutral exchange: refresh the interaction time only, no new row and no event.
            if (rel != null) {
                characterEdgePort.applyCurrentState(new CharacterEdgeDraft(projectId,
                        fromEp.id(), toEp.id(), null, null, null, null, null, now));
            }
            return;
        }
        int oldAffinity = rel == null ? 0 : nz(rel.affinity());
        int oldTrust = rel == null ? 0 : nz(rel.trust());
        String oldState = rel == null ? null : rel.relationState();
        String baseType = null;
        if (rel == null) {
            // First write in this direction: start from the mirror row instead of zero. Otherwise
            // the pair begins at 0 on one side (v1.0 measured 55 against 4) and the jump of a
            // freshly created row pollutes the inertia of the relationship.
            CharacterRelationView mirror = findRelation(projectId, toEp, fromEp);
            if (mirror != null) {
                oldAffinity = nz(mirror.affinity());
                oldTrust = nz(mirror.trust());
                oldState = stateOf(oldAffinity, oldTrust);
                if (mirror.relationType() != null && !mirror.relationType().isBlank()) {
                    baseType = mirror.relationType();
                }
            }
        }
        // Significance shaping, applied once here for every source: saturation, negative channel,
        // salience. Callers keep passing their own deltas.
        RelationShift shift = shapeShift(oldAffinity, affinityDelta, trustDelta, reason);
        affinityDelta = shift.affinity();
        trustDelta = shift.trust();
        // Ceiling: positive change stops at what the current trust can support and the rest turns
        // into trust. Explicit large deltas are real events and skip this.
        if (affinityDelta > 0 && affinityDelta <= SOFT_CAP_DELTA_MAX) {
            int headroom = affinityCeiling(oldTrust) - oldAffinity;
            if (headroom <= 0) {
                trustDelta += Math.min(2, Math.max(1, affinityDelta));
                affinityDelta = 0;
            } else {
                affinityDelta = Math.min(affinityDelta, headroom);
            }
        }
        int newAffinity = clamp(oldAffinity + affinityDelta, -100, 100);
        // Trust is clamped on its own range; the 5-arg entry point still passes delta / 2.
        int newTrust = clamp(oldTrust + trustDelta, 0, 100);
        String newState = stateOf(newAffinity, newTrust);
        if (baseType == null || baseType.isBlank()) {
            // New relation with nothing to inherit: give it a readable starting type. A blank one
            // would surface as "unknown relation" in the graph and in NPC context; AI refinement
            // overwrites it with the real kinship or employment later.
            baseType = defaultTypeFor(reason, contentLanguageOf(projectId));
        }
        Long relationId = characterEdgePort.applyCurrentState(new CharacterEdgeDraft(projectId,
                fromEp.id(), toEp.id(), baseType, newState, null, newAffinity, newTrust, now));
        // D11: at the cap a delta can exist while the result changes nothing (100 plus 2 is still
        // 100), and the feed filled up with "affinity 100→100". The check is on the final values,
        // not the requested delta: clamping, shaping and the mirror baseline can all swallow it.
        boolean noActualChange = rel != null && newAffinity == oldAffinity && newTrust == oldTrust
                && java.util.Objects.equals(oldState, newState);
        if (noActualChange) {
            log.debug("[Learning] 关系无实际变化（不发布事件）: project={} {}→{} 停在 affinity={} trust={} state={}",
                    projectId, from, to, newAffinity, newTrust, newState);
        }
        // A tier change is the moment space re-evaluates: state code moved, so the decision layer
        // is asked whether to resubmit RELATION_JUMP. Submitted asynchronously, because this method
        // runs in a transaction and the decision must not hold its connection.
        if (oldState != null && !oldState.equals(newState)) {
            try {
                spaceDecisionPort.onRelationJump(projectId, from, oldState, newState,
                        from + " 与 " + to + " 的关系从「" + oldState + "」变为「" + newState
                                + "」（好感 " + oldAffinity + "→" + newAffinity + "）", null);
            } catch (Exception e) {
                log.debug("[Learning] 关系跨档触发判定提交失败（跳过）: project={} : {}", projectId, e.getMessage());
            }
        }
        AgentCallContext.recordStep(projectId, "agent_learning", "learning",
                "关系好感更新：" + from + "→" + to + " delta=" + affinityDelta + "/" + trustDelta
                        + "（affinity " + oldAffinity + "→" + newAffinity
                        + " trust " + oldTrust + "→" + newTrust + " 状态=" + newState
                        + " 整形=" + shift.salience() + "）", 0);
        log.info("[Learning] 关系好感更新：project={} {}→{} delta={}/{}（affinity {}→{} 状态={} 整形={}）",
                projectId, from, to, affinityDelta, trustDelta, oldAffinity, newAffinity,
                newState, shift.salience());
        if (!noActualChange) {
            recordRelationShift(projectId, relationId, fromEp, toEp, oldState, oldAffinity, oldTrust,
                    newAffinity, newTrust, newState, affinityDelta, trustDelta, reason, shift.importance());
        }
    }

    /**
     * One dialog round between two characters: both directions move by the same delta.
     */
    public void applyDialogPairDelta(Long projectId, String refA, String refB, int delta, String reason) {
        if (refA == null || refB == null || refA.equals(refB)) {
            return;
        }
        // Seed both directions before applying the delta; otherwise the second call inherits the
        // first change as its baseline and one round is counted twice (1, then 1+1).
        seedDirection(projectId, refA, refB, reason);
        seedDirection(projectId, refB, refA, reason);
        updateRelation(projectId, refA, refB, delta, reason);
        updateRelation(projectId, refB, refA, delta, reason);
    }

    /**
     * Creates the row for one direction without changing numbers, inheriting from the mirror row.
     *
     * <p>Same baseline rule as {@link #updateRelation}, minus the delta of the current exchange.</p>
     */
    private void seedDirection(Long projectId, String fromRef, String toRef, String reason) {
        if (!relationsEnabled || projectId == null) {
            return;
        }
        String from = trimRef(fromRef);
        String to = trimRef(toRef);
        if (from == null || to == null || from.equals(to)) {
            return;
        }
        Endpoint fromEp = resolveEndpoint(projectId, from);
        Endpoint toEp = resolveEndpoint(projectId, to);
        if (fromEp == null || toEp == null) {
            return;
        }
        if (findRelation(projectId, fromEp, toEp) != null) {
            return;
        }
        CharacterRelationView mirror = findRelation(projectId, toEp, fromEp);
        if (mirror == null) {
            // Neither direction exists yet: create an empty baseline. The type must not be blank -
            // this is the "just met" moment, and the graph and NPC context read it as a real label.
            characterEdgePort.applyCurrentState(new CharacterEdgeDraft(projectId,
                    fromEp.id(), toEp.id(), defaultTypeFor(reason, contentLanguageOf(projectId)),
                    null, null, null, null, null));
            return;
        }
        int baseAffinity = nz(mirror.affinity());
        int baseTrust = nz(mirror.trust());
        String type = mirror.relationType() == null || mirror.relationType().isBlank()
                ? null : mirror.relationType();
        characterEdgePort.applyCurrentState(new CharacterEdgeDraft(projectId,
                fromEp.id(), toEp.id(), type, stateOf(baseAffinity, baseTrust), null,
                baseAffinity, baseTrust, null));
    }

    /**
     * Action hook: resolves the action target to a character and applies a one-way delta from the
     * actor. A ghost target (a name that is nobody) is not modelled.
     */
    public void applyActionDelta(Long projectId, String actorRef, String targetName, int delta, String reason) {
        String targetRef = resolveTargetRef(projectId, targetName);
        if (targetRef == null || targetRef.equals(actorRef)) {
            return;
        }
        updateRelation(projectId, actorRef, targetRef, delta, reason);
    }

    /**
     * Resolves an action target name to a project character ref, null when nothing matches.
     */
    public String resolveTargetRef(Long projectId, String targetName) {
        Endpoint ep = resolveEndpoint(projectId, targetName);
        return ep == null || ep.ref() == null ? null : ep.ref();
    }

    /**
     * Relation state machine: affinity and trust together decide the label.
     *
     * <p>hostile at or below -60, rival to -30, stranger below 15, acquaintance up to 45 (or high
     * affinity without the trust), friend above 45 with trust 40, intimate above 70 with trust 60.</p>
     */
    public static String stateOf(int affinity, int trust) {
        if (affinity <= HOSTILE_MAX) {
            return "hostile";
        }
        if (affinity <= RIVAL_MAX) {
            return "rival";
        }
        if (affinity < STRANGER_MIN) {
            return "stranger";
        }
        if (affinity > INTIMATE_MIN && trust >= INTIMATE_TRUST) {
            return "intimate";
        }
        if (affinity > FRIEND_MIN && trust >= FRIEND_TRUST) {
            return "friend";
        }
        return "acquaintance";
    }

    /**
     * Starting type of a new relation, before AI refinement names the real relationship.
     *
     * <p>Never blank: "unknown relation" reads like missing data rather than a relationship, and
     * this row is exactly the moment two people just met.</p>
     */
    static String defaultTypeFor(String reason) {
        return defaultTypeFor(reason, com.holzyn.actor.shared.view.ContentLanguage.ZH_CN);
    }

    /**
     * Same starting type in the world's own language.
     *
     * <p>The column holds display text (see {@code RelationLabels}), so a Chinese default in an
     * English world shows up in the relation panel and in every prompt that quotes the tie.</p>
     */
    static String defaultTypeFor(String reason, com.holzyn.actor.shared.view.ContentLanguage language) {
        String r = reason == null ? "" : reason;
        if (r.contains("途中") || r.contains("偶遇") || r.contains("擦肩") || r.contains("相遇")) {
            return com.holzyn.actor.shared.i18n.LocalizedText.of(
                    language, "点头之交", "a nodding acquaintance");
        }
        return com.holzyn.actor.shared.i18n.LocalizedText.of(language, "相识", "acquaintance");
    }

    /**
     * Chinese label of a relation state, delegated to {@code shared.util.RelationStates} so the
     * graph, the memory summary and the NPC context read the same vocabulary.
     */
    public static String stateLabel(String state) {
        return com.holzyn.actor.shared.util.RelationStates.label(state);
    }

    // ==================== Helpers ====================

    /** Resolves a name or ref to an endpoint; a name that matches nobody is a ghost and returns null. */
    private Endpoint resolveEndpoint(Long projectId, String refOrName) {
        String raw = trimRef(refOrName);
        if (raw == null) {
            return null;
        }
        // npc:{id} no longer encodes a type: an id resolves when actor_profile has the row.
        Long id = NpcRefs.idOf(raw);
        if (id != null) {
            CharacterProfileView profile = characterQueryPort.profileOf(id);
            // Soft-deleted characters leave dynamic relations, or rows and events keep a person who
            // no longer exists in the world.
            if (profile != null && profile.deleted()) {
                return null;
            }
            // Lenient like the old code: a valid ref whose profile row is gone still yields an
            // endpoint, because legacy data has relation rows pointing at characters deleted outright.
            return new Endpoint(NpcRefs.of(id), id, profile == null ? null : profile.name());
        }
        // Plain name: match against project characters (trimmed, case-insensitive). A miss is a
        // ghost endpoint - not a real person, so it takes part in no relations.
        if (projectId == null) {
            return null;
        }
        for (CharacterRefView ref : characterQueryPort.refsOfProject(projectId)) {
            if (ref != null && ref.id() != null
                    && raw.equalsIgnoreCase(ref.name() == null ? "" : ref.name().trim())) {
                return new Endpoint(NpcRefs.of(ref.id()), ref.id(), ref.name());
            }
        }
        return null;
    }

    /** Current row in the from-to direction, matched through the character query port. */
    private CharacterRelationView findRelation(Long projectId, Endpoint from, Endpoint to) {
        return characterQueryPort.relationBetween(projectId, from.id(), from.ref(), to.id(), to.ref());
    }

    /**
     * Publishes a manual relation change so the topology workbench can refresh live.
     *
     * <p>The canvas subscribes to the world event stream and previously only saw AI-driven
     * changes, so an edit in one tab left another tab stale. Downstream subscribers already skip
     * kind=relation, so this cannot trigger the learning loop back on itself.</p>
     */
    public void publishManualRelationEvent(Long projectId, CharacterRelationView rel, String action) {
        if (rel == null) {
            return;
        }
        try {
            List<String> refs = new ArrayList<>();
            if (rel.fromRef() != null && !rel.fromRef().isBlank()) {
                refs.add(rel.fromRef());
            }
            if (rel.toRef() != null && !rel.toRef().isBlank()) {
                refs.add(rel.toRef());
            }
            String fromName = rel.fromName() == null || rel.fromName().isBlank() ? "未知" : rel.fromName();
            String toName = rel.toName() == null || rel.toName().isBlank() ? "未知" : rel.toName();
            String act = action == null || action.isBlank() ? "update" : action;
            String verb = switch (act) {
                case "create" -> "新增";
                case "delete" -> "删除";
                default -> "更新";
            };
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("relationId", rel.relationId());
            payload.put("action", act);
            payload.put("fromRef", rel.fromRef() == null ? fromName : rel.fromRef());
            payload.put("toRef", rel.toRef() == null ? toName : rel.toRef());
            payload.put("fromName", fromName);
            payload.put("toName", toName);
            payload.put("relationType", rel.relationType());
            payload.put("affinity", rel.affinity());
            payload.put("trust", rel.trust());
            payload.put("relationState", rel.relationState());
            worldEventBus.publish(currentUserProvider.currentUserId(), projectId, EventSpec.builder()
                    .kind("relation")
                    .source("manual")
                    .characterRefs(refs)
                    .visibility("global")
                    .title("关系" + verb + "：" + fromName + (act.equals("create") ? " → " : " ↔ ") + toName)
                    .content("类型=" + (rel.relationType() == null ? "未填" : rel.relationType())
                            + "，好感=" + rel.affinity() + "，信任=" + rel.trust()
                            + "，状态=" + stateLabel(rel.relationState()))
                    .payloadJson(toJson(payload))
                    .sourceKey("manual:rel:" + rel.relationId() + ":" + act + ":" + System.nanoTime())
                    .build());
        } catch (Exception e) {
            log.warn("[关系CRUD] 手动关系事件发布失败: relation={} : {}", rel.relationId(), e.getMessage());
        }
    }

    /**
     * Decides whether one shift is told now, merged, or dropped.
     *
     * <p>A shift speaks when it crosses a tier, is important (conflict, broken trust), or the
     * pending window reached {@code event-min-delta}. A turning point may speak outside the daily
     * allowance but only once per game hour; ordinary creep gets one line per pair per day, keyed
     * by the pair because both directions describe the same change.</p>
     *
     * <p>The buffer lives here rather than in the event bus: the merge key is the relationship, and
     * only this write entry point knows which pair a shift belongs to.</p>
     */
    private void recordRelationShift(Long projectId, Long relationId, Endpoint from, Endpoint to,
                                     String oldState, int oldAffinity, int oldTrust,
                                     int newAffinity, int newTrust, String newState,
                                     int affinityDelta, int trustDelta, String reason, int importance) {
        if (projectId == null || relationId == null) {
            return; // no row means no merge key (ghost endpoint, or the row was never created)
        }
        PendingRelationShift fresh = new PendingRelationShift(relationId, from, to, oldState,
                oldAffinity, oldTrust, newAffinity, newTrust, newState,
                affinityDelta, trustDelta, importance, 1, reason);
        boolean milestone = oldState == null || !oldState.equals(newState)
                || importance >= MILESTONE_IMPORTANCE;
        long gameSecond = currentGameSecond(projectId);
        long hour = gameSecond < 0 ? -1L : gameSecond / 3600L;
        long day = gameSecond < 0 ? -1L : gameSecond / 86400L;
        String pairKey = projectId + ":" + Math.min(from.id(), to.id()) + "-" + Math.max(from.id(), to.id());
        String bufferKey = projectId + ":" + relationId;
        java.util.concurrent.atomic.AtomicReference<PendingRelationShift> flushed =
                new java.util.concurrent.atomic.AtomicReference<>();
        // compute keeps the read-modify-write atomic per key; publishing happens outside the lock
        // so event bus IO never holds the bucket lock
        pendingRelationShifts.compute(bufferKey, (key, prev) -> {
            PendingRelationShift merged = prev == null ? fresh : prev.mergedWith(fresh);
            boolean worthTelling = milestone || Math.abs(merged.affinityDelta()) >= eventMinDelta
                    || Math.abs(merged.trustDelta()) >= eventMinDelta;
            if (!worthTelling) {
                return merged;
            }
            // A turning point may speak outside the daily allowance but only once per game hour;
            // ordinary creep gets one line per pair per day.
            boolean mayTell = milestone
                    ? mayNarrate(lastNarratedHour, pairKey, hour)
                    : mayNarrate(lastNarratedDay, pairKey, day);
            if (!mayTell) {
                // Drop the fragment rather than carry it over: the pair already spoke in this
                // window, so the next line would report a span that was told once already.
                return null;
            }
            if (hour >= 0) {
                lastNarratedHour.put(pairKey, hour);
            }
            if (day >= 0) {
                lastNarratedDay.put(pairKey, day);
            }
            flushed.set(merged);
            return null;
        });
        PendingRelationShift out = flushed.get();
        if (out != null) {
            publishRelationEvent(projectId, out);
        }
    }

    /**
     * Whether this pair may speak at {@code tick}; the caller records the tick once it does.
     *
     * <p>A negative tick means no clock, and then nothing is gated - that is the behaviour single
     * tests and clock-less worlds rely on.</p>
     */
    private boolean mayNarrate(Map<String, Long> gate, String key, long tick) {
        if (tick < 0L) {
            return true;
        }
        Long last = gate.get(key);
        return last == null || last.longValue() != tick;
    }

    /**
     * World output language, defaulting to Chinese when the port is absent or the read fails.
     */
    private com.holzyn.actor.shared.view.ContentLanguage contentLanguageOf(Long projectId) {
        if (worldSettingPort == null || projectId == null) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
        try {
            return worldSettingPort.contentLanguage(projectId);
        } catch (RuntimeException e) {
            return com.holzyn.actor.shared.view.ContentLanguage.DEFAULT;
        }
    }

    /** Current game second, -1 when no clock is wired or the clock cannot answer. */
    private long currentGameSecond(Long projectId) {
        if (simClock == null || projectId == null) {
            return -1L;
        }
        try {
            return simClock.gameSecond(projectId);
        } catch (Exception e) {
            return -1L;
        }
    }

    /**
     * Pending change: values before the window and after the latest shift, the accumulated delta,
     * how many exchanges it covers, and the latest reason.
     */
    private record PendingRelationShift(long relationId, Endpoint from, Endpoint to, String oldState,
                                        int oldAffinity, int oldTrust, int newAffinity, int newTrust,
                                        String newState, int affinityDelta, int trustDelta,
                                        int importance, int count, String reason) {

        /** Merges the next shift: earliest start, latest end, summed deltas, one more exchange. */
        PendingRelationShift mergedWith(PendingRelationShift next) {
            return new PendingRelationShift(relationId, from, to, oldState,
                    oldAffinity, oldTrust, next.newAffinity, next.newTrust, next.newState,
                    affinityDelta + next.affinityDelta, trustDelta + next.trustDelta,
                    Math.max(importance, next.importance), count + 1, next.reason);
        }

        /** Title: one sentence about the kind of turn this shift is. */
        String title() {
            String a = displayName(from);
            String b = displayName(to);
            if (oldState == null) {
                return a + " 结识了 " + b;
            }
            if (!oldState.equals(newState)) {
                return a + " 与 " + b + " 由" + stateLabel(oldState) + "转为" + stateLabel(newState);
            }
            if (importance >= MILESTONE_IMPORTANCE) {
                return affinityDelta < 0 ? a + " 与 " + b + " 起了龃龉" : a + " 与 " + b + " 交情更近了一层";
            }
            if (affinityDelta < 0) {
                return a + " 与 " + b + " 日渐生分";
            }
            return affinityDelta > 0 ? a + " 与 " + b + " 往来渐密" : a + " 与 " + b + " 越发信得过彼此";
        }

        /** Body: numbers from where to where, accumulated magnitude, exchanges, latest reason. */
        String content() {
            StringBuilder sb = new StringBuilder();
            if (oldState != null && !oldState.equals(newState)) {
                sb.append("关系由「").append(stateLabel(oldState)).append("」变为「")
                        .append(stateLabel(newState)).append("」；");
            }
            sb.append("好感 ").append(oldAffinity).append("→").append(newAffinity)
                    .append("（累计 Δ").append(affinityDelta);
            if (count > 1) {
                sb.append("，").append(count).append(" 次往来");
            }
            sb.append("），信任 ").append(oldTrust).append("→").append(newTrust)
                    .append("，状态=").append(stateLabel(newState));
            if (reason != null && !reason.isBlank()) {
                sb.append("；起因：").append(reason.trim());
            }
            return sb.toString();
        }
    }

    /**
     * Publishes the shift as a world event. The new values are passed in because the caller just
     * computed them; reading the row back would be a second round trip and could pick up someone
     * else's concurrent write.
     */
    private void publishRelationEvent(Long projectId, PendingRelationShift shift) {
        try {
            List<String> refs = new ArrayList<>();
            if (shift.from().ref() != null) {
                refs.add(shift.from().ref());
            }
            if (shift.to().ref() != null) {
                refs.add(shift.to().ref());
            }
            if (refs.isEmpty()) {
                return; // both ends are ghosts (no real character), so there is nobody to tell about
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("relationId", shift.relationId());
            payload.put("fromRef", shift.from().ref() == null ? shift.from().name() : shift.from().ref());
            payload.put("toRef", shift.to().ref() == null ? shift.to().name() : shift.to().ref());
            payload.put("fromName", shift.from().name());
            payload.put("toName", shift.to().name());
            payload.put("delta", shift.affinityDelta());
            payload.put("affinity", shift.newAffinity());
            payload.put("trust", shift.newTrust());
            payload.put("relationState", shift.newState());
            payload.put("fromState", shift.oldState());
            payload.put("count", shift.count());
            payload.put("reason", shift.reason() == null ? "" : shift.reason());
            // Importance varies by source; a constant 3 gave memory and entropy statistics no
            // signal about which change actually mattered.
            payload.put("importance", shift.importance());
            worldEventBus.publish(currentUserProvider.currentUserId(), projectId, EventSpec.builder()
                    .kind("relation")
                    .source("learning")
                    .characterRefs(refs)
                    .visibility("global")
                    .importance(shift.importance())
                    .title(shift.title())
                    .content(shift.content())
                    .payloadJson(toJson(payload))
                    .sourceKey("learning:rel:" + shift.relationId() + ":" + System.nanoTime())
                    .build());
        } catch (Exception e) {
            log.warn("[Learning] 关系变迁事件发布失败: relation={} : {}", shift.relationId(), e.getMessage());
        }
    }

    /** Display name of an endpoint, falling back to the "unknown" label. */
    private static String displayName(Endpoint e) {
        return e.name() == null || e.name().isBlank() ? "未知" : e.name();
    }

    /** Trimmed ref, null for blank input. */
    private static String trimRef(String s) {
        if (s == null || s.isBlank()) {
            return null;
        }
        return s.trim();
    }

    /** Clamps to [min, max]. */
    private static int clamp(int v, int min, int max) {
        return Math.max(min, Math.min(max, v));
    }

    /** Nullable number as int; legacy rows really do carry null in both columns. */
    private static int nz(Integer v) {
        return v == null ? 0 : v;
    }

    /** Payload as JSON; an empty object on failure, so publishing never breaks on serialisation. */
    private static String toJson(Map<String, Object> payload) {
        try {
            return MAPPER.writeValueAsString(payload);
        } catch (Exception e) {
            return "{}";
        }
    }

    /**
     * Endpoint of one side of a relation.
     *
     * <p>The id is primitive on purpose: ghosts are rejected during resolution and return null, so
     * everything that reaches this record does have one.</p>
     */
    private record Endpoint(String ref, long id, String name) {
    }
}
