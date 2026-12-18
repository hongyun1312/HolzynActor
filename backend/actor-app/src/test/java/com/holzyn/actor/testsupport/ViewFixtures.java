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
import com.holzyn.actor.shared.dto.character.ActionLogView;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.dto.character.AgentProfileView;
import com.holzyn.actor.shared.dto.character.CharacterGoalView;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.character.CharacterRelationView;
import com.holzyn.actor.shared.dto.character.CrowdActionView;
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.port.character.ActionPlanCommandPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.character.AgentProfilePort;
import com.holzyn.actor.shared.port.character.CharacterEdgePort;
import com.holzyn.actor.shared.port.character.CharacterGoalPort;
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
 * Test fixtures for the contract views.
 *
 * They exist because replaced entities with records under shared.dto, which left a CharacterProfileView with 23
 * components and an ActionPlanView with 13. Writing out the full constructor at every call site would turn a single
 * widening of a view into hundreds of call sites to touch, and would drown the real assertions on name, affinity or
 * status in nulls. Each view therefore gets a mutable builder with sensible defaults, so a test writes only the fields
 * it cares about and leaves the rest to the defaults.
 *
 * The defaults are chosen from the implicit premise of most cases: projectId=1, type=special and status=active. Leaving
 * them null would force every test to restate which project it runs in. The id however has no default, because it is the
 * value under assertion and guessing one would let a wrong-row bug pass silently in the tests.
 *
 * Mockito mocks are not used because a record has value semantics for equals and hashCode, so a mock would fail an
 * assertion written as contains(view) merely because the references differ.
 */
public final class ViewFixtures {

    private ViewFixtures() {
    }

    /**
     * Opens a builder of the character profile view, empty except for id=0, projectId=1, type=special and not
     * soft-deleted.
     */
    public static Profile profile() {
        return new Profile();
    }

    /**
     * Shorthand for a special-type character in project 1, built from the character ID and name.
     */
    public static CharacterProfileView npc(long id, String name) {
        return profile().id(id).name(name).build();
    }

    /**
     * Shorthand for a common-type character in project 1, built from the character ID and name.
     */
    public static CharacterProfileView commonNpc(long id, String name) {
        return profile().id(id).name(name).type("common").build();
    }

    /**
     * Shorthand for a soft-deleted character, which paths such as dynamic relations are expected to ignore.
     */
    public static CharacterProfileView deletedNpc(long id, String name) {
        return profile().id(id).name(name).deleted(true).build();
    }

    /**
     * Mutable builder of the character profile view.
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

        /** Sets the character ID, which stays required because the asserted primary key takes no default. */
        public Profile id(Long value) {
            this.id = value;
            return this;
        }

        /** Sets the character ID through the primitive long overload of the same field. */
        public Profile id(long value) {
            this.id = value;
            return this;
        }

        /** Sets the character name. */
        public Profile name(String value) {
            this.name = value;
            return this;
        }

        /** Sets the character type, either special or common. */
        public Profile type(String value) {
            this.type = value;
            return this;
        }

        /** Sets the owning project. */
        public Profile projectId(Long value) {
            this.projectId = value;
            return this;
        }

        /** Sets the identifier of the location the character is at. */
        public Profile locationId(Long value) {
            this.locationId = value;
            return this;
        }

        /** Sets the name of the location the character is at. */
        public Profile location(String value) {
            this.location = value;
            return this;
        }

        /** Sets the developmental stage. */
        public Profile stage(String value) {
            this.stage = value;
            return this;
        }

        /** Sets whether the character is deceased. */
        public Profile deceased(boolean value) {
            this.deceased = value;
            return this;
        }

        /** Sets whether the character is a player character. */
        public Profile player(boolean value) {
            this.player = value;
            return this;
        }

        /** Sets whether the character row is soft-deleted. */
        public Profile deleted(boolean value) {
            this.deleted = value;
            return this;
        }

        /** Sets the importance of the character. */
        public Profile importance(Integer value) {
            this.importance = value;
            return this;
        }

        /** Sets the persona JSON. */
        public Profile personaJson(String value) {
            this.personaJson = value;
            return this;
        }

        /** Sets the current activity as shown to players. */
        public Profile currentActivity(String value) {
            this.currentActivity = value;
            return this;
        }

        /** Sets the occupation. */
        public Profile occupation(String value) {
            this.occupation = value;
            return this;
        }

        /** Sets the title or honorific. */
        public Profile title(String value) {
            this.title = value;
            return this;
        }

        /** Sets the gender. */
        public Profile gender(String value) {
            this.gender = value;
            return this;
        }

        /** Sets the race. */
        public Profile race(String value) {
            this.race = value;
            return this;
        }

        /** Sets the secondary race. */
        public Profile subRace(String value) {
            this.subRace = value;
            return this;
        }

        /** Sets the age. */
        public Profile age(Integer value) {
            this.age = value;
            return this;
        }

        /** Sets the affiliation, such as a family, a sect or a shop. */
        public Profile affiliation(String value) {
            this.affiliation = value;
            return this;
        }

        /** Sets the character detail. */
        public Profile detail(String value) {
            this.detail = value;
            return this;
        }

        /**
         * Builds the character profile view.
         */
        public CharacterProfileView build() {
            return new CharacterProfileView(id, name, title, gender, race, age, affiliation, occupation, importance,
                    protagonist, personaJson, detail, type, location, locationId, currentActivity, stage, createdAt,
                    deceased, player, projectId, subRace, deleted);
        }
    }

    /**
     * Opens a builder of the agent profile view, empty except for agentType=character and brainLevel=L2, with
     * reflection and planning enabled.
     */
    public static Agent agent() {
        return new Agent();
    }

    /**
     * Mutable builder of the agent profile view.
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

        /** Sets the profile ID. */
        public Agent profileId(Long value) {
            this.profileId = value;
            return this;
        }

        /** Sets the agent type. */
        public Agent agentType(String value) {
            this.agentType = value;
            return this;
        }

        /** Sets the related character ID. */
        public Agent agentRefId(Long value) {
            this.agentRefId = value;
            return this;
        }

        /** Sets the brain level, one of L1, L2 and L3. */
        public Agent brainLevel(String value) {
            this.brainLevel = value;
            return this;
        }

        /** Sets the model tier. */
        public Agent modelTier(String value) {
            this.modelTier = value;
            return this;
        }

        /** Sets the decision frequency. */
        public Agent decisionFrequency(String value) {
            this.decisionFrequency = value;
            return this;
        }

        /** Sets whether thinking is enabled, where 1 means on. */
        public Agent thinkingEnabled(Integer value) {
            this.thinkingEnabled = value;
            return this;
        }

        /** Sets whether planning is enabled, where 1 means on. */
        public Agent planningEnabled(Integer value) {
            this.planningEnabled = value;
            return this;
        }

        /** Sets whether reflection is enabled, where 1 means on. */
        public Agent reflectionEnabled(Integer value) {
            this.reflectionEnabled = value;
            return this;
        }

        /** Sets the game day of the last reflection. */
        public Agent lastReflectGameDay(Long value) {
            this.lastReflectGameDay = value;
            return this;
        }

        /** Sets how many reflections have already run today. */
        public Agent reflectCountToday(Integer value) {
            this.reflectCountToday = value;
            return this;
        }

        /** Sets the memory budget. */
        public Agent memoryBudget(Integer value) {
            this.memoryBudget = value;
            return this;
        }

        /** Sets the AI budget per tick. */
        public Agent aiBudgetPerTick(Integer value) {
            this.aiBudgetPerTick = value;
            return this;
        }

        /**
         * Builds the agent profile view.
         */
        public AgentProfileView build() {
            return new AgentProfileView(profileId, agentType, agentRefId, brainLevel, modelTier, decisionFrequency,
                    thinkingEnabled, planningEnabled, reflectionEnabled, lastReflectGameDay, reflectCountToday,
                    memoryBudget, aiBudgetPerTick);
        }
    }

    /**
     * Opens a builder of the action plan view, empty except for status=pending and triggerType=realtime.
     */
    public static Plan plan() {
        return new Plan();
    }

    /**
     * Mutable builder of the action plan view.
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

        /** Sets the plan ID. */
        public Plan planId(Long value) {
            this.planId = value;
            return this;
        }

        /** Sets the character ID. */
        public Plan characterId(Long value) {
            this.characterId = value;
            return this;
        }

        /** Sets the action JSON. */
        public Plan actionJson(String value) {
            this.actionJson = value;
            return this;
        }

        /** Sets the trigger type. */
        public Plan triggerType(String value) {
            this.triggerType = value;
            return this;
        }

        /** Sets the status. */
        public Plan status(String value) {
            this.status = value;
            return this;
        }

        /** Sets the scheduled time on the real clock. */
        public Plan plannedTime(LocalDateTime value) {
            this.plannedTime = value;
            return this;
        }

        /** Sets the event ID. */
        public Plan eventId(Long value) {
            this.eventId = value;
            return this;
        }

        /** Sets the creation time. */
        public Plan createdAt(LocalDateTime value) {
            this.createdAt = value;
            return this;
        }

        /** Sets the conversation ID. */
        public Plan conversationId(Long value) {
            this.conversationId = value;
            return this;
        }

        /** Sets the scheduled game second. */
        public Plan plannedGameSecond(Long value) {
            this.plannedGameSecond = value;
            return this;
        }

        /** Sets the execution time. */
        public Plan executedAt(LocalDateTime value) {
            this.executedAt = value;
            return this;
        }

        /** Sets the adjudication conclusion. */
        public Plan verdict(String value) {
            this.verdict = value;
            return this;
        }

        /** Sets the adjudication reason code. */
        public Plan reasonCode(String value) {
            this.reasonCode = value;
            return this;
        }

        /**
         * Builds the action plan view.
         */
        public ActionPlanView build() {
            return new ActionPlanView(planId, characterId, actionJson, triggerType, status, plannedTime, eventId,
                    createdAt, conversationId, plannedGameSecond, executedAt, verdict, reasonCode);
        }
    }

    /**
     * Opens an empty builder of the character relation view.
     */
    public static Relation relation() {
        return new Relation();
    }

    /**
     * Mutable builder of the character relation view.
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

        /** Sets the source character ID. */
        public Relation fromId(Long value) {
            this.fromCharacterId = value;
            return this;
        }

        /** Sets the target character ID. */
        public Relation toId(Long value) {
            this.toCharacterId = value;
            return this;
        }

        /** Sets the source reference. */
        public Relation fromRef(String value) {
            this.fromRef = value;
            return this;
        }

        /** Sets the target reference. */
        public Relation toRef(String value) {
            this.toRef = value;
            return this;
        }

        /** Sets the source name. */
        public Relation fromName(String value) {
            this.fromName = value;
            return this;
        }

        /** Sets the target name. */
        public Relation toName(String value) {
            this.toName = value;
            return this;
        }

        /** Sets the relation type. */
        public Relation type(String value) {
            this.relationType = value;
            return this;
        }

        /** Sets the relation status. */
        public Relation state(String value) {
            this.relationState = value;
            return this;
        }

        /** Sets the affinity. */
        public Relation affinity(Integer value) {
            this.affinity = value;
            return this;
        }

        /** Sets the trust. */
        public Relation trust(Integer value) {
            this.trust = value;
            return this;
        }

        /** Sets the relation row ID. */
        public Relation relationId(Long value) {
            this.relationId = value;
            return this;
        }

        /** Sets the relation description. */
        public Relation description(String value) {
            this.description = value;
            return this;
        }

        /**
         * Builds the relation view.
         */
        public CharacterRelationView build() {
            return new CharacterRelationView(fromCharacterId, toCharacterId, fromRef, toRef, fromName, toName,
                    relationType, relationState, affinity, relationId, trust, description);
        }
    }

    /**
     * Shorthand for a bidirectional relation, whose two references are built as npc:{id}.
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
     * Opens a builder of the character goal view, empty except for status=active and priority=3.
     */
    public static Goal goal() {
        return new Goal();
    }

    /**
     * Mutable builder of the character goal view.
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

        /** Sets the title. */
        public Goal title(String value) {
            this.title = value;
            return this;
        }

        /** Sets the description. */
        public Goal description(String value) {
            this.description = value;
            return this;
        }

        /** Sets the priority. */
        public Goal priority(Integer value) {
            this.priority = value;
            return this;
        }

        /** Sets the goal ID. */
        public Goal goalId(Long value) {
            this.goalId = value;
            return this;
        }

        /** Sets the project ID. */
        public Goal projectId(Long value) {
            this.projectId = value;
            return this;
        }

        /** Sets the agent reference. */
        public Goal agentRef(String value) {
            this.agentRef = value;
            return this;
        }

        /** Sets the status. */
        public Goal status(String value) {
            this.status = value;
            return this;
        }

        /** Sets the completion time. */
        public Goal finishedAt(LocalDateTime value) {
            this.finishedAt = value;
            return this;
        }

        /** Sets the game day of the last progress. */
        public Goal progressGameDay(Long value) {
            this.progressGameDay = value;
            return this;
        }

        /** Sets the reason the goal is blocked. */
        public Goal blockedReason(String value) {
            this.blockedReason = value;
            return this;
        }

        /** Sets the creation time. */
        public Goal createdAt(LocalDateTime value) {
            this.createdAt = value;
            return this;
        }

        /**
         * Builds the character goal view.
         */
        public CharacterGoalView build() {
            return new CharacterGoalView(title, description, priority, goalId, projectId, agentRef, status,
                    finishedAt, progressGameDay, blockedReason, createdAt);
        }
    }

    /**
     * Opens an empty builder of the action log view.
     */
    public static Log log() {
        return new Log();
    }

    /**
     * Mutable builder of the action log view.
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

        /** Sets the log ID. */
        public Log logId(Long value) {
            this.logId = value;
            return this;
        }

        /** Sets the character ID. */
        public Log characterId(Long value) {
            this.characterId = value;
            return this;
        }

        /** Sets the log time. */
        public Log logTime(LocalDateTime value) {
            this.logTime = value;
            return this;
        }

        /** Sets the summary. */
        public Log summary(String value) {
            this.summary = value;
            return this;
        }

        /** Sets the detail. */
        public Log detail(String value) {
            this.detail = value;
            return this;
        }

        /** Sets the referenced plan ID. */
        public Log planId(Long value) {
            this.planId = value;
            return this;
        }

        /** Sets the decision source. */
        public Log decisionSource(String value) {
            this.decisionSource = value;
            return this;
        }

        /** Sets the creation time. */
        public Log createdAt(LocalDateTime value) {
            this.createdAt = value;
            return this;
        }

        /**
         * Builds the action log view.
         */
        public ActionLogView build() {
            return new ActionLogView(logId, characterId, logTime, summary, detail, planId, decisionSource, createdAt);
        }
    }

    /**
     * Shorthand for a crowd action taken by ordinary NPCs, built from the action name, its type, the target and the
     * reason.
     */
    public static CrowdActionView crowd(String action, String type, String target, String reason) {
        return new CrowdActionView(action, type, target, reason);
    }

    // ==================== Port test doubles ====================

    /**
     * Builds a CharacterQueryPort by wrapping the mock repositories in the real adapter.
     *
 * Mocks of the port itself are avoided because unit tests before stubbed repositories, as 
     * when(characterRepository.findById(3L)).thenReturn(...). Mocking the whole port would force every stub to be
     * rewritten as profile().id(3).build() across dozens of files and thousands of lines while leaving the assertions
     * untouched. Wrapping the same mock repositories in the real adapter instead keeps the original stubbing, and the
     * port maps entities to views by itself, which is both the production implementation and the only mapping this layer
     * is meant to verify.
     *
     * Only the two repositories that matter are wired, while the goal and agent profile repositories are left as empty
     * mocks that need stubbing only when a port method reaches them. The parameters are the character profile repository
     * and the relation repository, and the result is the character query port backed by the real adapter.
     */
    public static CharacterQueryPort queryPort(ActorCharacterRepository characterRepository,
                                               ActorCharacterRelationRepository relationRepository) {
        return queryPort(characterRepository, relationRepository,
                (com.holzyn.actor.domain.character.service.CharacterService) null, null);
    }

    /**
     * Same as above but with the character facade, because the ownership check behind requireOwned goes through the
     * facade and without it the call only ends in a 500. The parameters are the character profile repository, the
     * relation repository and the optional character facade.
     */
    public static CharacterQueryPort queryPort(ActorCharacterRepository characterRepository,
                                               ActorCharacterRelationRepository relationRepository,
                                               com.holzyn.actor.domain.character.service.CharacterService
                                                       characterService) {
        return queryPort(characterRepository, relationRepository, characterService, null);
    }

    /**
     * Same as above but with the agent profile repository, since the brain level read by brainOf comes from
     * actor_agent_profile.
     *
     * brainOf is the only port method that reads actor_agent_profile, and an empty mock makes it always return null, so
     * the brain-level section stays empty in unit tests. A case that needs to verify that section simply passes the
     * repository in and stubs it, without mocking the whole port. The parameters are the character profile repository,
     * the relation repository and the agent profile repository.
     */
    public static CharacterQueryPort queryPort(ActorCharacterRepository characterRepository,
                                               ActorCharacterRelationRepository relationRepository,
                                               ActorAgentProfileRepository agentProfileRepository) {
        return queryPort(characterRepository, relationRepository, null, agentProfileRepository);
    }

    /**
     * Full variant that takes both the facade and the agent profile repository, where an absent agent profile
     * repository means an empty mock.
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
     * Builds the relation write port through the real adapter over the mock relation repository and the mock character
     * profile repository.
     */
    public static CharacterEdgePort edgePort(ActorCharacterRelationRepository relationRepository,
                                              ActorCharacterRepository characterRepository) {
        return new CharacterEdgePortAdapter(relationRepository, characterRepository);
    }

    /**
     * Builds the action plan read port through the real adapter over the mock plan repository.
     */
    public static ActionPlanPort planPort(ActorActionPlanRepository planRepository) {
        return new ActionPlanPortAdapter(planRepository, noProvider());
    }

    /**
     * Builds the action plan write port through the real adapter over the mock plan repository.
     */
    public static ActionPlanCommandPort planCommandPort(ActorActionPlanRepository planRepository) {
        return new ActionPlanCommandPortAdapter(planRepository);
    }

    /**
     * Builds the action log port through the real adapter over the mock log repository.
     */
    public static ActionLogPort logPort(ActorActionLogRepository logRepository) {
        return new ActionLogPortAdapter(logRepository);
    }

    /**
     * Builds the character goal port through the real adapter over the mock goal repository.
     */
    public static CharacterGoalPort goalPort(ActorCharacterGoalRepository goalRepository) {
        return new CharacterGoalPortAdapter(goalRepository);
    }

    /**
     * Builds the agent profile port through the real adapter over the mock profile repository.
     */
    public static AgentProfilePort agentProfilePort(ActorAgentProfileRepository profileRepository) {
        return new AgentProfilePortAdapter(profileRepository);
    }

    /**
     * An ObjectProvider that never resolves an instance, used for the optional dependencies of the adapters.
     */
    @SuppressWarnings("unchecked")
    public static <T> ObjectProvider<T> noProvider() {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        return provider;
    }

    /**
     * Builds the NPC runtime state port through the real adapter, where setActivity and setActivities delegate to the
     * original service, which may be real or a mock.
     */
    public static com.holzyn.actor.shared.port.character.NpcActivityPort activityPort(
            com.holzyn.actor.domain.npc.state.service.NpcActivityStateService stateService) {
        return new com.holzyn.actor.domain.npc.plugin.NpcActivityPortAdapter(provider(stateService));
    }

    /**
     * Builds the NPC inner state port through the real adapter, exposing the reading side of NpcStateService, with the
     * state repository used by the port's fallback read.
     */
    public static com.holzyn.actor.shared.port.character.NpcStatePort npcStatePort(
            com.holzyn.actor.domain.npc.state.service.NpcStateService stateService,
            com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository stateRepository) {
        return new com.holzyn.actor.domain.npc.plugin.NpcStatePortAdapter(provider(stateService), noProvider(),
                noProvider(), stateRepository);
    }

    /**
     * Builds the physiological port through the real adapter over the mock physiological service and the mock character
     * repository.
     */
    public static com.holzyn.actor.shared.port.character.PhysioPort physioPort(
            com.holzyn.actor.domain.npc.physio.PhysioNeedService physio,
            ActorCharacterRepository characterRepository) {
        return new com.holzyn.actor.domain.npc.plugin.PhysioPortAdapter(physio, characterRepository);
    }

    /**
     * Builds the crowd driver port through the real adapter, delegating the probabilistic, group-selection and
     * danger-driven paths.
     *
 * made the random source the third constructor argument. A fixed-seed stub is used here because this fixture
     * serves behavioural assertions such as the port forwarding to the npc service and does not care about the sampled
     * content; a case that needs fixed sampling should build the adapter itself with a controlled DeterministicRandom.
     */
    public static com.holzyn.actor.shared.port.character.CrowdDrivePort crowdDrivePort(
            com.holzyn.actor.domain.npc.state.service.NpcStateService stateService,
            ActorCharacterRepository characterRepository) {
        return crowdDrivePort(stateService, characterRepository, fixedRandomSource());
    }

    /**
     * Builds the crowd driver port through the real adapter with an explicit random source, over the mock inner state
     * service and the mock character repository.
     */
    public static com.holzyn.actor.shared.port.character.CrowdDrivePort crowdDrivePort(
            com.holzyn.actor.domain.npc.state.service.NpcStateService stateService,
            ActorCharacterRepository characterRepository,
            com.holzyn.actor.shared.kernel.DeterministicRandom deterministicRandom) {
        return new com.holzyn.actor.domain.npc.plugin.CrowdDrivePortAdapter(provider(stateService),
                characterRepository, deterministicRandom);
    }

    /**
 * A deterministic random source stub with a fixed seed, where every derivation returns the stream of the
     * same seed.
     */
    public static com.holzyn.actor.shared.kernel.DeterministicRandom fixedRandomSource() {
        com.holzyn.actor.shared.kernel.DeterministicRandom random =
                org.mockito.Mockito.mock(com.holzyn.actor.shared.kernel.DeterministicRandom.class);
        // lenient because the fixture is shared: most cases never reach a random derivation, and a strict stub would
        // report UnnecessaryStubbing for the absence of a call, which once failed all 9 cases of
        // DevelopmentalStageServiceTest
        org.mockito.Mockito.lenient().when(random.randomOf(
                        org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                        org.mockito.ArgumentMatchers.anyLong(), org.mockito.ArgumentMatchers.anyString()))
                .thenReturn(new java.util.Random(7L));
        org.mockito.Mockito.lenient().when(random.randomOf(org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(new java.util.Random(7L));
        return random;
    }

    /**
     * Builds the memory write port through the legacy bridge, whose write side calls AgentMemoryService one to one
     * without post-processing and without swallowing exceptions.
     */
    public static com.holzyn.actor.shared.port.memory.MemoryPort memoryPort(
            com.holzyn.actor.domain.memory.service.AgentMemoryService agentMemoryService) {
        return new com.holzyn.actor.app.wiring.LegacyMemoryPortAdapter(agentMemoryService);
    }

    /**
 * Builds the prompt catalog port through the transitional adapter, since keeps the five dialogue services 
     * reaching PromptSpecRegistry directly.
     *
     * A bare new PromptCatalogAdapter(null) is enough because the tests only read the temperature and output budget of
     * this port, and the adapter implements both as pure static calls into PromptSpecRegistry.temperatureOf and
     * maxOutputTokensOf that never touch the template service. A test that needs real rendering should mock
     * PromptTemplateService itself and then build the adapter, so that the temperature and budget stay identical to
     * production.
     */
    public static com.holzyn.actor.shared.port.PromptCatalog promptCatalog() {
        return new com.holzyn.actor.app.wiring.PromptCatalogAdapter(null);
    }

    /**
 * Builds the decision-chain context port through the transitional adapter, since keeps the dialogue code 
     * reaching the static AiCallContext directly.
     *
     * The adapter merely forwards to the static utility, and a block is skipped silently when no sink is registered, so
     * in a unit test this amounts to executing the action directly, exactly as the code under test behaved before the
     * migration.
     */
    public static com.holzyn.actor.shared.port.TraceContextPort traceContext() {
        return new com.holzyn.actor.domain.ops.plugin.TraceContextPortAdapter();
    }

    /**
     * Builds the memory read port through the transitional adapter, where retrieve delegates to AgentMemoryService and
     * the two table reads get null and degrade to empty lists, so only the read that is actually asserted needs a real
     * delegate.
     */
    public static com.holzyn.actor.shared.port.memory.MemoryQueryPort memoryQueryPort(
            com.holzyn.actor.domain.memory.service.AgentMemoryService agentMemoryService) {
        return new com.holzyn.actor.domain.memory.plugin.MemoryQueryPortAdapter(null, null, agentMemoryService, null);
    }

    /**
     * Builds the memory read port through the transitional adapter and attaches the L2 memory table, whose addition of
 * the core memory section turned the construction point into a four-argument one.
     *
     * Passing the repository through matters because classes under test such as reflection and planning used to hold
     * ActorMemoryRepository directly and their unit tests stub it by lookup on the status column. Wrapping the same
     * repository in the port keeps those stubs working, so the test still verifies production semantics rather than a
     * rewritten port behaviour.
     */
    public static com.holzyn.actor.shared.port.memory.MemoryQueryPort memoryQueryPort(
            com.holzyn.actor.domain.memory.repository.ActorMemoryRepository memoryRepository,
            com.holzyn.actor.domain.memory.service.AgentMemoryService agentMemoryService) {
        return new com.holzyn.actor.domain.memory.plugin.MemoryQueryPortAdapter(memoryRepository, null,
                agentMemoryService, null);
    }

    /**
 * Builds the AI context port through the transitional adapter, since keeps four classes on the growth side
     * from reaching AiContextInjector directly.
     *
     * The adapter forwards to the injector unchanged, so the existing stubs of memoryChainContext and worldBrief keep
     * working and no test needs a second set of port stubs. A null injector makes every port method return an empty
     * string.
     */
    public static com.holzyn.actor.shared.port.agent.AgentContextPort contextPort(
            com.holzyn.actor.domain.agent.context.AiContextInjector injector) {
        return new com.holzyn.actor.domain.agent.plugin.AgentContextPortAdapter(provider(injector));
    }

    /**
 * Builds the growth runtime switch port through the transitional adapter, since keeps WorldEngine,
     * AgentRuntime and DevelopmentalGatingStrategy in the agent package from reaching GrowthProperties directly.
     *
     * The adapter takes the configuration instance from the provider on every call, so the existing test pattern of
     * setting the field first and changing the configuration afterwards keeps working. A null configuration makes every
     * port method return a safe default.
     */
    public static com.holzyn.actor.shared.port.growth.GrowthRuntimePort growthRuntimePort(
            com.holzyn.actor.domain.growth.config.GrowthProperties properties) {
        return new com.holzyn.actor.domain.growth.plugin.GrowthRuntimePortAdapter(provider(properties));
    }

    /**
 * Builds the dialogue port through the transitional adapter, since keeps the memory domain from reaching the
     * three conversation repositories and ConversationService directly.
     *
     * The adapter forwards to the three repositories unchanged, so the existing unit tests that stub repositories keep
     * working. The ownership check behind conversationOfOwned reads ActorConversation.userId, so a test that builds a
     * conversation must set that column, otherwise the read side returns null.
     */
    public static com.holzyn.actor.shared.port.dialogue.ConversationPort conversationPort(
            com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository conversationRepository,
            com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository messageRepository,
            com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository memberRepository) {
        return new com.holzyn.actor.domain.dialogue.plugin.ConversationPortAdapter(
                provider(conversationRepository), provider(messageRepository), provider(memberRepository),
                noProvider());
    }

    /**
     * An ObjectProvider that always returns the given instance, used where an optional adapter dependency needs the real
     * service. The value may be null.
     */
    @SuppressWarnings("unchecked")
    public static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
