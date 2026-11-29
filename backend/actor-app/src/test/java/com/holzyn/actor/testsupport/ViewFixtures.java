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

package com.holzyn.actor.testsupport;

import com.holzyn.actor.domain.npc.action.repository.ActorActionLogRepository;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.goal.repository.ActorCharacterGoalRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorAgentProfileRepository;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.dto.ActionLogView;
import com.holzyn.actor.shared.dto.ActionPlanView;
import com.holzyn.actor.shared.dto.AgentProfileView;
import com.holzyn.actor.shared.dto.CharacterGoalView;
import com.holzyn.actor.shared.dto.CharacterProfileView;
import com.holzyn.actor.shared.dto.CharacterRelationView;
import com.holzyn.actor.shared.dto.CrowdActionView;
import com.holzyn.actor.shared.port.ActionLogPort;
import com.holzyn.actor.shared.port.ActionPlanCommandPort;
import com.holzyn.actor.shared.port.ActionPlanPort;
import com.holzyn.actor.shared.port.AgentProfilePort;
import com.holzyn.actor.shared.port.CharacterEdgePort;
import com.holzyn.actor.shared.port.CharacterGoalPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.domain.npc.plugin.ActionLogPortAdapter;
import com.holzyn.actor.domain.npc.plugin.ActionPlanCommandPortAdapter;
import com.holzyn.actor.app.wiring.ActionPlanPortAdapter;
import com.holzyn.actor.domain.npc.plugin.AgentProfilePortAdapter;
import com.holzyn.actor.domain.npc.plugin.CharacterEdgePortAdapter;
import com.holzyn.actor.domain.npc.plugin.CharacterGoalPortAdapter;
import com.holzyn.actor.domain.npc.plugin.CharacterQueryPortAdapter;
import org.springframework.beans.factory.ObjectProvider;

import java.time.LocalDateTime;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 契约视图的测试夹具。
 *
 * <p><b>为什么需要它</b>：R3 把实体换成 {@code shared.dto} 的 record 之后，一个
 * {@code CharacterProfileView} 有 23 个分量、{@code ActionPlanView} 有 13 个。测试里若每处都写
 * 全参构造，改一个「加宽视图」就要动几百个调用点，且真正的断言（名字/好感/状态）
 * 会淹没在 {@code null} 里。这里给每个视图一个<b>可变 builder + 合理默认值</b>：
 * 测试只写它关心的字段，其余取默认。</p>
 *
 * <p><b>为什么默认值这样取</b>：{@code projectId=1}、{@code type=special}、
 * {@code status=active} 是绝大多数用例的隐含前提；改为 {@code null} 会让每个测试都得先补一遍
 * 「我在哪个项目」。但<b>不默认</b> {@code id}——id 是被断言的对象，猜一个会让「取错行」这种
 * bug 在测试里静默通过。</p>
 *
 * <p><b>为什么不是 Mockito mock</b>：record 的 {@code equals}/{@code hashCode} 是值语义，
 * 断言 {@code contains(view)} 时 mock 会因引用不同而失败。</p>
 */
public final class ViewFixtures {

    private ViewFixtures() {
    }

    /**
     * 角色档案 builder（{@code CharacterProfileView}）。
     *
     * @return 空 builder（{@code id=0}、{@code projectId=1}、{@code type=special}、未软删）
     */
    public static Profile profile() {
        return new Profile();
    }

    /**
     * 快捷构造：项目 1 的特殊型角色。
     *
     * @param id 角色 ID
     *
     * @param name 角色名
     *
     * @return 视图
     */
    public static CharacterProfileView npc(long id, String name) {
        return profile().id(id).name(name).build();
    }

    /**
     * 快捷构造：项目 1 的普通型（common）角色。
     *
     * @param id 角色 ID
     *
     * @param name 角色名
     *
     * @return 视图
     */
    public static CharacterProfileView commonNpc(long id, String name) {
        return profile().id(id).name(name).type("common").build();
    }

    /**
     * 快捷构造：已软删的角色（动态关系等路径应当忽略它）。
     *
     * @param id 角色 ID
     *
     * @param name 角色名
     *
     * @return 视图
     */
    public static CharacterProfileView deletedNpc(long id, String name) {
        return profile().id(id).name(name).deleted(true).build();
    }

    /**
     * 角色档案可变 builder。
     */
    public static final class Profile {

        private Long id;
        private String name = "角色";
        private String title;
        private String gender;
        private String race;
        private Integer age;
        private String affiliation;
        private String occupation;
        private Integer importance = 2;
        private boolean protagonist;
        private String personaJson;
        private String detail;
        private String type = "special";
        private String location;
        private Long locationId;
        private String currentActivity;
        private String stage = "adult";
        private LocalDateTime createdAt;
        private boolean deceased;
        private boolean player;
        private Long projectId = 1L;
        private String subRace;
        private boolean deleted;

        /**
         * 角色 ID（必填——被断言的主键不设默认）。
         *
         * @param value ID
         *
         * @return this
         */
        public Profile id(Long value) {
            this.id = value;
            return this;
        }

        /**
         * 角色 ID（原始类型重载）。
         *
         * @param value ID
         *
         * @return this
         */
        public Profile id(long value) {
            this.id = value;
            return this;
        }

        /**
         * 角色名。
         *
         * @param value 名称
         *
         * @return this
         */
        public Profile name(String value) {
            this.name = value;
            return this;
        }

        /**
         * 角色类型（{@code special}/{@code common}）。
         *
         * @param value 类型
         *
         * @return this
         */
        public Profile type(String value) {
            this.type = value;
            return this;
        }

        /**
         * 所属项目。
         *
         * @param value 项目 ID
         *
         * @return this
         */
        public Profile projectId(Long value) {
            this.projectId = value;
            return this;
        }

        /**
         * 所在地点 ID。
         *
         * @param value 地点 ID
         *
         * @return this
         */
        public Profile locationId(Long value) {
            this.locationId = value;
            return this;
        }

        /**
         * 所在地点名。
         *
         * @param value 地点名
         *
         * @return this
         */
        public Profile location(String value) {
            this.location = value;
            return this;
        }

        /**
         * 成长阶段。
         *
         * @param value 阶段
         *
         * @return this
         */
        public Profile stage(String value) {
            this.stage = value;
            return this;
        }

        /**
         * 是否已故。
         *
         * @param value true=已故
         *
         * @return this
         */
        public Profile deceased(boolean value) {
            this.deceased = value;
            return this;
        }

        /**
         * 是否玩家角色。
         *
         * @param value true=玩家
         *
         * @return this
         */
        public Profile player(boolean value) {
            this.player = value;
            return this;
        }

        /**
         * 是否软删。
         *
         * @param value true=已软删
         *
         * @return this
         */
        public Profile deleted(boolean value) {
            this.deleted = value;
            return this;
        }

        /**
         * 重要度。
         *
         * @param value 重要度
         *
         * @return this
         */
        public Profile importance(Integer value) {
            this.importance = value;
            return this;
        }

        /**
         * 人设 JSON。
         *
         * @param value JSON
         *
         * @return this
         */
        public Profile personaJson(String value) {
            this.personaJson = value;
            return this;
        }

        /**
         * 当前活动（对外文案）。
         *
         * @param value 活动
         *
         * @return this
         */
        public Profile currentActivity(String value) {
            this.currentActivity = value;
            return this;
        }

        /**
         * 职业。
         *
         * @param value 职业
         *
         * @return this
         */
        public Profile occupation(String value) {
            this.occupation = value;
            return this;
        }

        /**
         * 称谓/头衔。
         *
         * @param value 头衔
         *
         * @return this
         */
        public Profile title(String value) {
            this.title = value;
            return this;
        }

        /**
         * 性别。
         *
         * @param value 性别
         *
         * @return this
         */
        public Profile gender(String value) {
            this.gender = value;
            return this;
        }

        /**
         * 种族。
         *
         * @param value 种族
         *
         * @return this
         */
        public Profile race(String value) {
            this.race = value;
            return this;
        }

        /**
         * 次级种族。
         *
         * @param value 次级种族
         *
         * @return this
         */
        public Profile subRace(String value) {
            this.subRace = value;
            return this;
        }

        /**
         * 年龄。
         *
         * @param value 年龄
         *
         * @return this
         */
        public Profile age(Integer value) {
            this.age = value;
            return this;
        }

        /**
         * 归属（家族/门派/店铺）。
         *
         * @param value 归属
         *
         * @return this
         */
        public Profile affiliation(String value) {
            this.affiliation = value;
            return this;
        }

        /**
         * 角色详情。
         *
         * @param value 详情
         *
         * @return this
         */
        public Profile detail(String value) {
            this.detail = value;
            return this;
        }

        /**
         * 构建视图。
         *
         * @return 角色档案视图
         */
        public CharacterProfileView build() {
            return new CharacterProfileView(id, name, title, gender, race, age, affiliation, occupation, importance,
                    protagonist, personaJson, detail, type, location, locationId, currentActivity, stage, createdAt,
                    deceased, player, projectId, subRace, deleted);
        }
    }

    /**
     * Agent 档案 builder（{@code AgentProfileView}）。
     *
     * @return 空 builder（{@code agentType=character}、{@code brainLevel=L2}、反思/规划开启）
     */
    public static Agent agent() {
        return new Agent();
    }

    /**
     * Agent 档案可变 builder。
     */
    public static final class Agent {

        private Long profileId;
        private String agentType = "character";
        private Long agentRefId;
        private String brainLevel = "L2";
        private String modelTier;
        private String decisionFrequency;
        private Integer thinkingEnabled = 1;
        private Integer planningEnabled = 1;
        private Integer reflectionEnabled = 1;
        private Long lastReflectGameDay;
        private Integer reflectCountToday;
        private Integer memoryBudget;
        private Integer aiBudgetPerTick;

        /**
         * 档案 ID。
         *
         * @param value ID
         *
         * @return this
         */
        public Agent profileId(Long value) {
            this.profileId = value;
            return this;
        }

        /**
         * Agent 类型。
         *
         * @param value 类型
         *
         * @return this
         */
        public Agent agentType(String value) {
            this.agentType = value;
            return this;
        }

        /**
         * 关联角色 ID。
         *
         * @param value 角色 ID
         *
         * @return this
         */
        public Agent agentRefId(Long value) {
            this.agentRefId = value;
            return this;
        }

        /**
         * 脑力档位。
         *
         * @param value 档位（L1/L2/L3）
         *
         * @return this
         */
        public Agent brainLevel(String value) {
            this.brainLevel = value;
            return this;
        }

        /**
         * 模型档位。
         *
         * @param value 档位
         *
         * @return this
         */
        public Agent modelTier(String value) {
            this.modelTier = value;
            return this;
        }

        /**
         * 决策频率。
         *
         * @param value 频率
         *
         * @return this
         */
        public Agent decisionFrequency(String value) {
            this.decisionFrequency = value;
            return this;
        }

        /**
         * 是否开思考。
         *
         * @param value 1=开
         *
         * @return this
         */
        public Agent thinkingEnabled(Integer value) {
            this.thinkingEnabled = value;
            return this;
        }

        /**
         * 是否开规划。
         *
         * @param value 1=开
         *
         * @return this
         */
        public Agent planningEnabled(Integer value) {
            this.planningEnabled = value;
            return this;
        }

        /**
         * 是否开反思。
         *
         * @param value 1=开
         *
         * @return this
         */
        public Agent reflectionEnabled(Integer value) {
            this.reflectionEnabled = value;
            return this;
        }

        /**
         * 上次反思游戏日。
         *
         * @param value 游戏日
         *
         * @return this
         */
        public Agent lastReflectGameDay(Long value) {
            this.lastReflectGameDay = value;
            return this;
        }

        /**
         * 今日已反思次数。
         *
         * @param value 次数
         *
         * @return this
         */
        public Agent reflectCountToday(Integer value) {
            this.reflectCountToday = value;
            return this;
        }

        /**
         * 记忆预算。
         *
         * @param value 预算
         *
         * @return this
         */
        public Agent memoryBudget(Integer value) {
            this.memoryBudget = value;
            return this;
        }

        /**
         * 每 tick AI 预算。
         *
         * @param value 预算
         *
         * @return this
         */
        public Agent aiBudgetPerTick(Integer value) {
            this.aiBudgetPerTick = value;
            return this;
        }

        /**
         * 构建视图。
         *
         * @return Agent 档案视图
         */
        public AgentProfileView build() {
            return new AgentProfileView(profileId, agentType, agentRefId, brainLevel, modelTier, decisionFrequency,
                    thinkingEnabled, planningEnabled, reflectionEnabled, lastReflectGameDay, reflectCountToday,
                    memoryBudget, aiBudgetPerTick);
        }
    }

    /**
     * 行动预案 builder（{@code ActionPlanView}）。
     *
     * @return 空 builder（{@code status=pending}、{@code triggerType=realtime}）
     */
    public static Plan plan() {
        return new Plan();
    }

    /**
     * 行动预案可变 builder。
     */
    public static final class Plan {

        private Long planId;
        private Long characterId;
        private String actionJson = "{}";
        private String triggerType = "realtime";
        private String status = "pending";
        private LocalDateTime plannedTime;
        private Long eventId;
        private LocalDateTime createdAt;
        private Long conversationId;
        private Long plannedGameSecond;
        private LocalDateTime executedAt;
        private String verdict;
        private String reasonCode;

        /**
         * 预案 ID。
         *
         * @param value ID
         *
         * @return this
         */
        public Plan planId(Long value) {
            this.planId = value;
            return this;
        }

        /**
         * 角色 ID。
         *
         * @param value 角色 ID
         *
         * @return this
         */
        public Plan characterId(Long value) {
            this.characterId = value;
            return this;
        }

        /**
         * 行动 JSON。
         *
         * @param value JSON
         *
         * @return this
         */
        public Plan actionJson(String value) {
            this.actionJson = value;
            return this;
        }

        /**
         * 触发类型。
         *
         * @param value 类型
         *
         * @return this
         */
        public Plan triggerType(String value) {
            this.triggerType = value;
            return this;
        }

        /**
         * 状态。
         *
         * @param value 状态
         *
         * @return this
         */
        public Plan status(String value) {
            this.status = value;
            return this;
        }

        /**
         * 计划时间（真实时钟）。
         *
         * @param value 时间
         *
         * @return this
         */
        public Plan plannedTime(LocalDateTime value) {
            this.plannedTime = value;
            return this;
        }

        /**
         * 事件 ID。
         *
         * @param value 事件 ID
         *
         * @return this
         */
        public Plan eventId(Long value) {
            this.eventId = value;
            return this;
        }

        /**
         * 创建时间。
         *
         * @param value 时间
         *
         * @return this
         */
        public Plan createdAt(LocalDateTime value) {
            this.createdAt = value;
            return this;
        }

        /**
         * 会话 ID。
         *
         * @param value 会话 ID
         *
         * @return this
         */
        public Plan conversationId(Long value) {
            this.conversationId = value;
            return this;
        }

        /**
         * 计划游戏秒。
         *
         * @param value 游戏秒
         *
         * @return this
         */
        public Plan plannedGameSecond(Long value) {
            this.plannedGameSecond = value;
            return this;
        }

        /**
         * 执行时间。
         *
         * @param value 时间
         *
         * @return this
         */
        public Plan executedAt(LocalDateTime value) {
            this.executedAt = value;
            return this;
        }

        /**
         * 判定结论。
         *
         * @param value 结论
         *
         * @return this
         */
        public Plan verdict(String value) {
            this.verdict = value;
            return this;
        }

        /**
         * 判定原因码。
         *
         * @param value 原因码
         *
         * @return this
         */
        public Plan reasonCode(String value) {
            this.reasonCode = value;
            return this;
        }

        /**
         * 构建视图。
         *
         * @return 行动预案视图
         */
        public ActionPlanView build() {
            return new ActionPlanView(planId, characterId, actionJson, triggerType, status, plannedTime, eventId,
                    createdAt, conversationId, plannedGameSecond, executedAt, verdict, reasonCode);
        }
    }

    /**
     * 关系边 builder（{@code CharacterRelationView}）。
     *
     * @return 空 builder
     */
    public static Relation relation() {
        return new Relation();
    }

    /**
     * 关系边可变 builder。
     */
    public static final class Relation {

        private Long fromCharacterId;
        private Long toCharacterId;
        private String fromRef;
        private String toRef;
        private String fromName;
        private String toName;
        private String relationType = "未知关系";
        private String relationState = "stranger";
        private Integer affinity = 0;
        private Long relationId;
        private Integer trust = 0;
        private String description;

        /**
         * 起点角色 ID。
         *
         * @param value 角色 ID
         *
         * @return this
         */
        public Relation fromId(Long value) {
            this.fromCharacterId = value;
            return this;
        }

        /**
         * 终点角色 ID。
         *
         * @param value 角色 ID
         *
         * @return this
         */
        public Relation toId(Long value) {
            this.toCharacterId = value;
            return this;
        }

        /**
         * 起点引用。
         *
         * @param value 引用
         *
         * @return this
         */
        public Relation fromRef(String value) {
            this.fromRef = value;
            return this;
        }

        /**
         * 终点引用。
         *
         * @param value 引用
         *
         * @return this
         */
        public Relation toRef(String value) {
            this.toRef = value;
            return this;
        }

        /**
         * 起点名。
         *
         * @param value 名称
         *
         * @return this
         */
        public Relation fromName(String value) {
            this.fromName = value;
            return this;
        }

        /**
         * 终点名。
         *
         * @param value 名称
         *
         * @return this
         */
        public Relation toName(String value) {
            this.toName = value;
            return this;
        }

        /**
         * 关系类型。
         *
         * @param value 类型
         *
         * @return this
         */
        public Relation type(String value) {
            this.relationType = value;
            return this;
        }

        /**
         * 关系状态。
         *
         * @param value 状态
         *
         * @return this
         */
        public Relation state(String value) {
            this.relationState = value;
            return this;
        }

        /**
         * 好感。
         *
         * @param value 好感
         *
         * @return this
         */
        public Relation affinity(Integer value) {
            this.affinity = value;
            return this;
        }

        /**
         * 信任。
         *
         * @param value 信任
         *
         * @return this
         */
        public Relation trust(Integer value) {
            this.trust = value;
            return this;
        }

        /**
         * 关系行 ID。
         *
         * @param value ID
         *
         * @return this
         */
        public Relation relationId(Long value) {
            this.relationId = value;
            return this;
        }

        /**
         * 关系描述。
         *
         * @param value 描述
         *
         * @return this
         */
        public Relation description(String value) {
            this.description = value;
            return this;
        }

        /**
         * 构建视图。
         *
         * @return 关系视图
         */
        public CharacterRelationView build() {
            return new CharacterRelationView(fromCharacterId, toCharacterId, fromRef, toRef, fromName, toName,
                    relationType, relationState, affinity, relationId, trust, description);
        }
    }

    /**
     * 快捷构造：一条双向关系（两端 ref 按 {@code npc:{id}} 拼好）。
     *
     * @param relationId 关系行 ID
     *
     * @param fromId 起点角色 ID
     *
     * @param toId 终点角色 ID
     *
     * @param affinity 好感
     *
     * @param trust 信任
     *
     * @return 关系视图
     */
    public static CharacterRelationView edge(long relationId, long fromId, long toId, int affinity, int trust) {
        return relation().relationId(relationId)
                .fromId(fromId).toId(toId)
                .fromRef("npc:" + fromId).toRef("npc:" + toId)
                .fromName("角色" + fromId).toName("角色" + toId)
                .affinity(affinity).trust(trust)
                .build();
    }

    /**
     * 角色目标 builder（{@code CharacterGoalView}）。
     *
     * @return 空 builder（{@code status=active}、{@code priority=3}）
     */
    public static Goal goal() {
        return new Goal();
    }

    /**
     * 角色目标可变 builder。
     */
    public static final class Goal {

        private String title = "目标";
        private String description;
        private Integer priority = 3;
        private Long goalId;
        private Long projectId = 1L;
        private String agentRef;
        private String status = "active";
        private LocalDateTime finishedAt;
        private Long progressGameDay;
        private String blockedReason;
        private LocalDateTime createdAt;

        /**
         * 标题。
         *
         * @param value 标题
         *
         * @return this
         */
        public Goal title(String value) {
            this.title = value;
            return this;
        }

        /**
         * 描述。
         *
         * @param value 描述
         *
         * @return this
         */
        public Goal description(String value) {
            this.description = value;
            return this;
        }

        /**
         * 优先级。
         *
         * @param value 优先级
         *
         * @return this
         */
        public Goal priority(Integer value) {
            this.priority = value;
            return this;
        }

        /**
         * 目标 ID。
         *
         * @param value ID
         *
         * @return this
         */
        public Goal goalId(Long value) {
            this.goalId = value;
            return this;
        }

        /**
         * 项目 ID。
         *
         * @param value 项目 ID
         *
         * @return this
         */
        public Goal projectId(Long value) {
            this.projectId = value;
            return this;
        }

        /**
         * Agent 引用。
         *
         * @param value 引用
         *
         * @return this
         */
        public Goal agentRef(String value) {
            this.agentRef = value;
            return this;
        }

        /**
         * 状态。
         *
         * @param value 状态
         *
         * @return this
         */
        public Goal status(String value) {
            this.status = value;
            return this;
        }

        /**
         * 完成时间。
         *
         * @param value 时间
         *
         * @return this
         */
        public Goal finishedAt(LocalDateTime value) {
            this.finishedAt = value;
            return this;
        }

        /**
         * 进度游戏日。
         *
         * @param value 游戏日
         *
         * @return this
         */
        public Goal progressGameDay(Long value) {
            this.progressGameDay = value;
            return this;
        }

        /**
         * 阻塞原因。
         *
         * @param value 原因
         *
         * @return this
         */
        public Goal blockedReason(String value) {
            this.blockedReason = value;
            return this;
        }

        /**
         * 创建时间。
         *
         * @param value 时间
         *
         * @return this
         */
        public Goal createdAt(LocalDateTime value) {
            this.createdAt = value;
            return this;
        }

        /**
         * 构建视图。
         *
         * @return 角色目标视图
         */
        public CharacterGoalView build() {
            return new CharacterGoalView(title, description, priority, goalId, projectId, agentRef, status,
                    finishedAt, progressGameDay, blockedReason, createdAt);
        }
    }

    /**
     * 行动日志 builder（{@code ActionLogView}）。
     *
     * @return 空 builder
     */
    public static Log log() {
        return new Log();
    }

    /**
     * 行动日志可变 builder。
     */
    public static final class Log {

        private Long logId;
        private Long characterId;
        private LocalDateTime logTime = LocalDateTime.now();
        private String summary;
        private String detail;
        private Long planId;
        private String decisionSource;
        private LocalDateTime createdAt;

        /**
         * 日志 ID。
         *
         * @param value ID
         *
         * @return this
         */
        public Log logId(Long value) {
            this.logId = value;
            return this;
        }

        /**
         * 角色 ID。
         *
         * @param value 角色 ID
         *
         * @return this
         */
        public Log characterId(Long value) {
            this.characterId = value;
            return this;
        }

        /**
         * 日志时间。
         *
         * @param value 时间
         *
         * @return this
         */
        public Log logTime(LocalDateTime value) {
            this.logTime = value;
            return this;
        }

        /**
         * 摘要。
         *
         * @param value 摘要
         *
         * @return this
         */
        public Log summary(String value) {
            this.summary = value;
            return this;
        }

        /**
         * 详情。
         *
         * @param value 详情
         *
         * @return this
         */
        public Log detail(String value) {
            this.detail = value;
            return this;
        }

        /**
         * 预案 ID。
         *
         * @param value 预案 ID
         *
         * @return this
         */
        public Log planId(Long value) {
            this.planId = value;
            return this;
        }

        /**
         * 决策来源。
         *
         * @param value 来源
         *
         * @return this
         */
        public Log decisionSource(String value) {
            this.decisionSource = value;
            return this;
        }

        /**
         * 创建时间。
         *
         * @param value 时间
         *
         * @return this
         */
        public Log createdAt(LocalDateTime value) {
            this.createdAt = value;
            return this;
        }

        /**
         * 构建视图。
         *
         * @return 行动日志视图
         */
        public ActionLogView build() {
            return new ActionLogView(logId, characterId, logTime, summary, detail, planId, decisionSource, createdAt);
        }
    }

    /**
     * 快捷构造：普通 NPC 的群体行动（{@code CrowdActionView}）。
     *
     * @param action 行动名
     *
     * @param type 行动类型
     *
     * @param target 目标
     *
     * @param reason 理由
     *
     * @return 群体行动视图
     */
    public static CrowdActionView crowd(String action, String type, String target, String reason) {
        return new CrowdActionView(action, type, target, reason);
    }

    // ==================== 端口测试替身 ====================

    /**
     * 用<b>真实适配器</b>包住 mock 仓储，构造 {@link CharacterQueryPort}。
     *
     * <p><b>为什么不用 mock 端口</b>：R3 之前的单元测试都按仓储打桩（
     * {@code when(characterRepository.findById(3L)).thenReturn(...)}）。若把端口整个 mock 掉，
     * 每处打桩都得改写成 {@code profile().id(3).build()}，几十个文件、上千行，
     * 而断言的语义一点没变。用真适配器包住同一个 mock 仓储，测试保留原有打桩口径，
     * 端口自然把实体映射成视图——这既是生产实现，也是这一层唯一该被验证的映射。</p>
     *
     * <p>只关切身相关的两个仓储：目标/Agent 档案仓储给空 mock（端口方法被调用时才需要打桩）。</p>
     *
     * @param characterRepository 角色档案仓储（mock）
     *
     * @param relationRepository 关系仓储（mock）
     *
     * @return 角色查询端口（真适配器）
     */
    public static CharacterQueryPort queryPort(ActorCharacterRepository characterRepository,
                                               ActorCharacterRelationRepository relationRepository) {
        return queryPort(characterRepository, relationRepository,
                (com.holzyn.actor.domain.character.service.CharacterService) null, null);
    }

    /**
     * 同上，但带角色门面（{@code requireOwned} 的归属校验走门面，缺它就只剩 500）。
     *
     * @param characterRepository 角色档案仓储（mock）
     *
     * @param relationRepository 关系仓储（mock）
     *
     * @param characterService 角色门面（mock，可空）
     *
     * @return 角色查询端口（真适配器）
     */
    public static CharacterQueryPort queryPort(ActorCharacterRepository characterRepository,
                                               ActorCharacterRelationRepository relationRepository,
                                               com.holzyn.actor.domain.character.service.CharacterService
                                                       characterService) {
        return queryPort(characterRepository, relationRepository, characterService, null);
    }

    /**
     * 同上，但带 Agent 档案仓储（{@code brainOf} 的脑力档位来自 {@code actor_agent_profile}）。
     *
     * <p>{@code brainOf} 是端口里唯一读 {@code actor_agent_profile} 的方法：默认给空 mock 时它恒返回
     * {@code null}，于是「脑力段」在单测里永远为空。需要验证该段的用例把仓储传进来打桩即可，
     * 不必为此把整个端口 mock 掉。</p>
     *
     * @param characterRepository 角色档案仓储（mock）
     *
     * @param relationRepository 关系仓储（mock）
     *
     * @param agentProfileRepository Agent 档案仓储（mock）
     *
     * @return 角色查询端口（真适配器）
     */
    public static CharacterQueryPort queryPort(ActorCharacterRepository characterRepository,
                                               ActorCharacterRelationRepository relationRepository,
                                               ActorAgentProfileRepository agentProfileRepository) {
        return queryPort(characterRepository, relationRepository, null, agentProfileRepository);
    }

    /**
     * 全参版：门面与 Agent 档案仓储都给。
     *
     * @param characterRepository 角色档案仓储（mock）
     *
     * @param relationRepository 关系仓储（mock）
     *
     * @param characterService 角色门面（mock，可空）
     *
     * @param agentProfileRepository Agent 档案仓储（mock，可空=空 mock）
     *
     * @return 角色查询端口（真适配器）
     */
    public static CharacterQueryPort queryPort(ActorCharacterRepository characterRepository,
                                               ActorCharacterRelationRepository relationRepository,
                                               com.holzyn.actor.domain.character.service.CharacterService
                                                       characterService,
                                               ActorAgentProfileRepository agentProfileRepository) {
        return new CharacterQueryPortAdapter(characterRepository,
                agentProfileRepository == null ? mock(ActorAgentProfileRepository.class) : agentProfileRepository,
                mock(ActorCharacterGoalRepository.class),
                relationRepository == null ? mock(ActorCharacterRelationRepository.class) : relationRepository,
                new NpcTypeResolver(characterRepository),
                characterService == null ? noProvider() : provider(characterService));
    }

    /**
     * 用真实适配器构造关系写端口。
     *
     * @param relationRepository 关系仓储（mock）
     *
     * @param characterRepository 角色档案仓储（mock）
     *
     * @return 关系边端口（真适配器）
     */
    public static CharacterEdgePort edgePort(ActorCharacterRelationRepository relationRepository,
                                              ActorCharacterRepository characterRepository) {
        return new CharacterEdgePortAdapter(relationRepository, characterRepository);
    }

    /**
     * 用真实适配器构造行动预案读端口。
     *
     * @param planRepository 预案仓储（mock）
     *
     * @return 预案读端口
     */
    public static ActionPlanPort planPort(ActorActionPlanRepository planRepository) {
        return new ActionPlanPortAdapter(planRepository, noProvider());
    }

    /**
     * 用真实适配器构造行动预案写端口。
     *
     * @param planRepository 预案仓储（mock）
     *
     * @return 预案写端口
     */
    public static ActionPlanCommandPort planCommandPort(ActorActionPlanRepository planRepository) {
        return new ActionPlanCommandPortAdapter(planRepository);
    }

    /**
     * 用真实适配器构造行动日志端口。
     *
     * @param logRepository 日志仓储（mock）
     *
     * @return 行动日志端口
     */
    public static ActionLogPort logPort(ActorActionLogRepository logRepository) {
        return new ActionLogPortAdapter(logRepository);
    }

    /**
     * 用真实适配器构造角色目标端口。
     *
     * @param goalRepository 目标仓储（mock）
     *
     * @return 角色目标端口
     */
    public static CharacterGoalPort goalPort(ActorCharacterGoalRepository goalRepository) {
        return new CharacterGoalPortAdapter(goalRepository);
    }

    /**
     * 用真实适配器构造 Agent 档案端口。
     *
     * @param profileRepository 档案仓储（mock）
     *
     * @return Agent 档案端口
     */
    public static AgentProfilePort agentProfilePort(ActorAgentProfileRepository profileRepository) {
        return new AgentProfilePortAdapter(profileRepository);
    }

    /**
     * 永远取不到实例的 {@link ObjectProvider}（适配器里的可选依赖）。
     *
     * @param <T> 目标类型
     *
     * @return 空 provider
     */
    @SuppressWarnings("unchecked")
    public static <T> ObjectProvider<T> noProvider() {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return provider;
    }

    /**
     * 用真实适配器构造 NPC 运行态端口（{@code setActivity}/{@code setActivities} 走原服务）。
     *
     * @param stateService 运行态服务（真实或 mock）
     *
     * @return 运行态端口
     */
    public static com.holzyn.actor.shared.port.NpcActivityPort activityPort(
            com.holzyn.actor.domain.npc.state.service.NpcActivityStateService stateService) {
        return new com.holzyn.actor.domain.npc.plugin.NpcActivityPortAdapter(provider(stateService));
    }

    /**
     * 用真实适配器构造 NPC 内态端口（{@code NpcStateService} 的读面）。
     *
     * @param stateService 内态服务（mock）
     *
     * @param stateRepository 内态仓储（mock；端口兜底读用）
     *
     * @return 内态端口
     */
    public static com.holzyn.actor.shared.port.NpcStatePort npcStatePort(
            com.holzyn.actor.domain.npc.state.service.NpcStateService stateService,
            com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository stateRepository) {
        return new com.holzyn.actor.domain.npc.plugin.NpcStatePortAdapter(provider(stateService), noProvider(),
                noProvider(), stateRepository);
    }

    /**
     * 用真实适配器构造生理/人群驱动端口。
     *
     * @param physio 生理服务（mock）
     *
     * @param characterRepository 角色仓储（mock）
     *
     * @return 生理端口
     */
    public static com.holzyn.actor.shared.port.PhysioPort physioPort(
            com.holzyn.actor.domain.npc.physio.PhysioNeedService physio,
            ActorCharacterRepository characterRepository) {
        return new com.holzyn.actor.domain.npc.plugin.PhysioPortAdapter(physio, characterRepository);
    }

    /**
     * 用真实适配器构造人群驱动端口（概率化/群体选择/危险驱动三条委托）。
     *
     * <p><b>R4b-B2：随机源是第三个构造参数</b>。这里给一个固定种子的桩——本夹具服务的是
     * 「端口能转发到 npc 服务」这类行为断言，不关心抽样内容；需要固定抽样的用例应自己
     * 构造适配器并传入受控的 {@code DeterministicRandom}。</p>
     *
     * @param stateService 内态服务（mock）
     *
     * @param characterRepository 角色仓储（mock）
     *
     * @return 人群驱动端口
     */
    public static com.holzyn.actor.shared.port.CrowdDrivePort crowdDrivePort(
            com.holzyn.actor.domain.npc.state.service.NpcStateService stateService,
            ActorCharacterRepository characterRepository) {
        return crowdDrivePort(stateService, characterRepository, fixedRandomSource());
    }

    /**
     * 用真实适配器构造人群驱动端口（可指定随机源）。
     *
     * @param stateService 内态服务（mock）
     *
     * @param characterRepository 角色仓储（mock）
     *
     * @param deterministicRandom 确定性随机源
     *
     * @return 人群驱动端口
     */
    public static com.holzyn.actor.shared.port.CrowdDrivePort crowdDrivePort(
            com.holzyn.actor.domain.npc.state.service.NpcStateService stateService,
            ActorCharacterRepository characterRepository,
            com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        return new com.holzyn.actor.domain.npc.plugin.CrowdDrivePortAdapter(provider(stateService),
                characterRepository, deterministicRandom);
    }

    /**
     * 固定种子的确定性随机源桩（R4b-B2）：所有派生都返回同一颗种子的流。
     *
     * @return 桩实现
     */
    public static com.holzyn.actor.shared.kernel.DeterministicRandom fixedRandomSource() {
        com.holzyn.actor.shared.kernel.DeterministicRandom random =
                org.mockito.Mockito.mock(com.holzyn.actor.shared.kernel.DeterministicRandom.class);
        // lenient：本夹具是**共用**的——多数用例根本不触发随机派生，严格桩会把
        // 「没有调用」判成 UnnecessaryStubbing（实测：DevelopmentalStageServiceTest 9 例全红）。
        org.mockito.Mockito.lenient().when(random.randomOf(
                        org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(new java.util.Random(7L));
        org.mockito.Mockito.lenient().when(random.randomOf(org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(new java.util.Random(7L));
        return random;
    }

    /**
     * 用遗留桥接构造记忆写端口（写入面 1:1 直调 {@code AgentMemoryService}，不加工、不吞异常）。
     *
     * @param agentMemoryService 遗留记忆实现（mock）
     *
     * @return 记忆端口
     */
    public static com.holzyn.actor.shared.port.MemoryPort memoryPort(
            com.holzyn.actor.domain.memory.service.AgentMemoryService agentMemoryService) {
        return new com.holzyn.actor.app.wiring.LegacyMemoryPortAdapter(agentMemoryService);
    }

    /**
     * 用过渡适配器构造提示词目录端口（dialogue 五个服务不再直连 {@code PromptSpecRegistry}）。
     *
     * <p><b>为什么可以直接 {@code new PromptCatalogAdapter(null)}</b>：本端口在测试里只被读
     * 「温度 / 输出额度」两项，而这两项的适配器实现是<b>纯静态</b>
     * （{@code PromptSpecRegistry.temperatureOf / maxOutputTokensOf}），不碰模板服务。
     * 需要真实渲染的测试应该自己 mock {@code PromptTemplateService} 再构造适配器。</p>
     *
     * @return 提示词目录端口（温度/额度与生产完全同源）
     */
    public static com.holzyn.actor.shared.port.PromptCatalog promptCatalog() {
        return new com.holzyn.actor.app.wiring.PromptCatalogAdapter(null);
    }

    /**
     * 用过渡适配器构造决策链路上下文端口（dialogue 不再直连静态 {@code AiCallContext}）。
     *
     * <p>适配器只是转调静态工具，未注册 sink 时块内静默跳过——单测里等于「直接执行 action」，
     * 与被测代码迁移前的行为一致。</p>
     *
     * @return 上下文端口
     */
    public static com.holzyn.actor.shared.port.TraceContextPort traceContext() {
        return new com.holzyn.actor.domain.ops.plugin.TraceContextPortAdapter();
    }

    /**
     * 用过渡适配器构造记忆读端口（{@code retrieve} 委托 {@code AgentMemoryService}；两个表读面传
     * {@code null} 退化为空列表——只有被断言的那条读面需要真实委托）。
     *
     * @param agentMemoryService 遗留记忆实现（mock）
     *
     * @return 记忆读端口
     */
    public static com.holzyn.actor.shared.port.MemoryQueryPort memoryQueryPort(
            com.holzyn.actor.domain.memory.service.AgentMemoryService agentMemoryService) {
        return new com.holzyn.actor.domain.memory.plugin.MemoryQueryPortAdapter(null, null, agentMemoryService, null);
    }

    /**
     * 用过渡适配器构造记忆读端口，并接上 L2 记忆表（读面新增核心记忆段后构造点变 4 参）。
     *
     * <p><b>为什么要把仓储透传进去</b>：反思/计划等被测类原先直接持有
     * {@code ActorMemoryRepository}，它们的单测按「按状态查表」打桩。让端口包住同一个仓储，
     * 既有打桩继续生效——测的仍是生产语义，而不是重写一遍端口行为。</p>
     *
     * @param memoryRepository L2 记忆仓储（mock）
     *
     * @param agentMemoryService 遗留记忆实现（mock）
     *
     * @return 记忆读端口
     */
    public static com.holzyn.actor.shared.port.MemoryQueryPort memoryQueryPort(
            com.holzyn.actor.domain.memory.repository.ActorMemoryRepository memoryRepository,
            com.holzyn.actor.domain.memory.service.AgentMemoryService agentMemoryService) {
        return new com.holzyn.actor.domain.memory.plugin.MemoryQueryPortAdapter(memoryRepository, null,
                agentMemoryService, null);
    }

    /**
     * 用过渡适配器构造 AI 上下文端口（growth 侧 4 个类不再直连 {@code AiContextInjector}）。
     *
     * <p>适配器原样转调注入器，所以既有测试对注入器的打桩（{@code memoryChainContext} /
     * {@code worldBrief}）继续有效——不需要在每个测试里重写一套端口打桩。</p>
     *
     * @param injector 上下文注入器（mock；可空=端口所有方法返回空串）
     *
     * @return 上下文端口
     */
    public static com.holzyn.actor.shared.port.AgentContextPort contextPort(
            com.holzyn.actor.domain.agent.context.AiContextInjector injector) {
        return new com.holzyn.actor.domain.agent.plugin.AgentContextPortAdapter(provider(injector));
    }

    /**
     * 用过渡适配器构造成长域运行期开关端口（agent 的 WorldEngine / AgentRuntime /
     * DevelopmentalGatingStrategy 不再直连 {@code GrowthProperties}）。
     *
     * <p>适配器每次调用都从 provider 重新取配置实例，所以测试里「先 setField 再改配置」
     * 的既有写法继续有效。</p>
     *
     * @param properties 成长域配置（可空=端口全部返回安全默认值）
     *
     * @return 运行期开关端口
     */
    public static com.holzyn.actor.shared.port.GrowthRuntimePort growthRuntimePort(
            com.holzyn.actor.domain.growth.config.GrowthProperties properties) {
        return new com.holzyn.actor.domain.growth.plugin.GrowthRuntimePortAdapter(provider(properties));
    }

    /**
     * 用过渡适配器构造对话端口（记忆域不再直连会话三仓 + {@code ConversationService}）。
     *
     * <p>适配器原样转调三个仓储，所以既有「按仓储打桩」的单测继续生效；
     * {@code conversationOfOwned} 的属主校验读 {@code ActorConversation.userId}，
     * 测试构造会话时必须置该列（否则读面返回 null）。</p>
     *
     * @param conversationRepository 会话仓储（mock）
     *
     * @param messageRepository 消息仓储（mock）
     *
     * @param memberRepository 成员仓储（mock）
     *
     * @return 对话端口
     */
    public static com.holzyn.actor.shared.port.ConversationPort conversationPort(
            com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository conversationRepository,
            com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository messageRepository,
            com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository memberRepository) {
        return new com.holzyn.actor.domain.dialogue.plugin.ConversationPortAdapter(
                provider(conversationRepository), provider(messageRepository), provider(memberRepository),
                noProvider());
    }

    /**
     * 永远返回给定实例的 {@link ObjectProvider}（适配器里的可选依赖需要真实服务时用）。
     *
     * @param value 实例（可空）
     *
     * @param <T> 目标类型
     *
     * @return provider
     */
    @SuppressWarnings("unchecked")
    public static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
