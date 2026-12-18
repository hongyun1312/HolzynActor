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

package com.holzyn.actor.domain.agent.initiative.service;

import com.holzyn.actor.domain.agent.event.EventSpec;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.npc.goal.entity.ActorActionPlan;
import com.holzyn.actor.domain.npc.goal.repository.ActorActionPlanRepository;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.relation.entity.ActorCharacterRelation;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.agent.ActionAdjudicationPort;
import com.holzyn.actor.domain.world.config.WorldLoopProperties;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.fact.entity.ActorWorldFact;
import com.holzyn.actor.domain.world.fact.entity.ActorWorldFactKnowledge;
import com.holzyn.actor.domain.world.fact.repository.ActorWorldFactKnowledgeRepository;
import com.holzyn.actor.domain.world.fact.repository.ActorWorldFactRepository;
import com.holzyn.actor.domain.world.fact.service.WorldFactQuery;
import com.holzyn.actor.shared.dto.world.WorldFactView;
import com.holzyn.actor.shared.port.world.WorldEventQueryPort;
import com.holzyn.actor.domain.world.service.WorldClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Pageable;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NpcInitiativeServiceTest {

    private NpcInitiativeService service;
    private com.holzyn.actor.shared.port.world.WorldLoopPolicyPort policy;
    private ActorCharacterRepository characters;
    private com.holzyn.actor.shared.port.project.ProjectPort projects;
    private ActorActionPlanRepository plans;
    private ActorCharacterRelationRepository relations;
    private com.holzyn.actor.shared.port.world.WorldEventQueryPort events;
    private com.holzyn.actor.shared.port.world.WorldFactPort factQuery;

    /** The internal state service stub; the port adapter forwards to the service under test, so the test still stubs and asserts on the original methods. */
    private com.holzyn.actor.domain.npc.state.service.NpcStateService npcStatesMock;
    private WorldEventBus eventBus;
    private ActionAdjudicationPort adjudication;
    private WorldClockService worldClock;

    private ActorCharacter player;

    @BeforeEach
    void setUp() {
        characters = mock(ActorCharacterRepository.class);
        projects = mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        plans = mock(ActorActionPlanRepository.class);
        relations = mock(ActorCharacterRelationRepository.class);
        events = mock(WorldEventQueryPort.class);
        factQuery = mock(com.holzyn.actor.shared.port.world.WorldFactPort.class);
        eventBus = mock(WorldEventBus.class);
        adjudication = mock(com.holzyn.actor.shared.port.agent.ActionAdjudicationPort.class);
        worldClock = mock(WorldClockService.class);
        when(worldClock.currentEngineGameSecond(1L)).thenReturn(12_345L);
        policy = mock(com.holzyn.actor.shared.port.world.WorldLoopPolicyPort.class);
        when(policy.initiativePolicy()).thenReturn(
                new com.holzyn.actor.shared.dto.agent.InitiativePolicy(true, true, 3, 2, 3, true));

        service = new NpcInitiativeService(
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characters, relations),
                projects,
                com.holzyn.actor.testsupport.ViewFixtures.planPort(plans),
                com.holzyn.actor.testsupport.ViewFixtures.planCommandPort(plans),
                events, factQuery, eventBus, policy);
        ReflectionTestUtils.setField(service, "actionAdjudicationService", adjudication);
        ReflectionTestUtils.setField(service, "worldClockService", worldClock);

        player = character(77L, "traveler", "A", "player");
        when(characters.findFirstByProjectIdAndControllerAndDeletedOrderByIdAsc(1L, "player", 0))
                .thenReturn(Optional.of(player));
        when(characters.findById(77L)).thenReturn(Optional.of(player));
        // the player query goes through the contract read side profilesOfProject, where the adapter filters 
        // deleted=0, and the controller is no longer queried separately.
        when(characters.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(player));
        // project ownership comes from the P17 projection, id=1 with owner=9, and the project repository is no
        // longer injected.
        when(projects.projectOf(1L)).thenReturn(new com.holzyn.actor.shared.dto.project.ProjectView(1L, 9L, null, null));
        when(factQuery.byType(eq(1L), anyString(), anyString(), anyInt())).thenReturn(List.of());
        when(factQuery.knowledgeOf(eq(1L), anyString(), anyInt())).thenReturn(List.of());
        when(relations.findByProjectId(1L)).thenReturn(List.of());
        when(events.byCharacterRef(eq(1L), anyLong(), anyString())).thenReturn(List.of());
        when(plans.save(any(ActorActionPlan.class))).thenAnswer(inv -> {
            ActorActionPlan plan = inv.getArgument(0);
            plan.setId(100L);
            return plan;
        });
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    @Test
    @DisplayName("契约到期：建 initiative 计划，带父事件并走规则执行")
    void contractDueCreatesPlan() {
        ActorCharacter creditor = character(65L, "creditor", "B", null);
        when(characters.findById(65L)).thenReturn(Optional.of(creditor));
        WorldFactView contract = fact(3L, "contract", "contract:1", 10L,
                "{\"parties\":[\"npc:65\",\"npc:77\"]}");
        when(factQuery.byType(1L, "contract", "active", 200)).thenReturn(List.of(contract));

        int created = service.scan(1L, 100_000L);

        assertEquals(1, created);
        ArgumentCaptor<ActorActionPlan> captor = ArgumentCaptor.forClass(ActorActionPlan.class);
        verify(plans).save(captor.capture());
        assertEquals("initiative", captor.getValue().getTriggerType());
        assertTrue(captor.getValue().getActionJson().contains("\"causeEventId\":10"));
        assertTrue(captor.getValue().getActionJson().contains("\"kind\":\"contract\""));
        verify(adjudication).executeGated(captor.getValue().getId());
    }

    @Test
    @DisplayName("同地点：执行即到达，发布私密 initiative 通知并带因果")
    void sameLocationPublishesArrival() {
        ActorCharacter creditor = character(65L, "creditor", "A", null);
        when(characters.findById(65L)).thenReturn(Optional.of(creditor));
        WorldFactView contract = fact(3L, "contract", "contract:2", 11L,
                "{\"parties\":[\"npc:65\",\"npc:77\"]}");
        when(factQuery.byType(1L, "contract", "active", 200)).thenReturn(List.of(contract));
        when(eventBus.publish(anyLong(), anyLong(), any(EventSpec.class)))
                .thenReturn(new ActorEvent().toView());

        int created = service.scan(1L, 100_000L);

        assertEquals(1, created);
        ArgumentCaptor<EventSpec> spec = ArgumentCaptor.forClass(EventSpec.class);
        verify(eventBus, atLeastOnce()).publish(eq(9L), eq(1L), spec.capture());
        assertEquals("initiative", spec.getValue().getSource());
        assertEquals("private", spec.getValue().getVisibility());
        assertEquals(11L, spec.getValue().getCauseEventId());
        assertTrue(spec.getValue().getCharacterRefs().contains("npc:77"));
        assertTrue(spec.getValue().getTitle().contains("来找你"));
        assertEquals(27L, spec.getValue().getGameHour());
    }

    @Test
    @DisplayName("Authority 到达未传时刻：从世界时钟补 gameHour，不落成 0001 年")
    void authorityArrivalUsesWorldClock() {
        ActorCharacter creditor = character(65L, "creditor", "A", null);
        when(characters.findById(65L)).thenReturn(Optional.of(creditor));
        when(eventBus.publish(anyLong(), anyLong(), any(EventSpec.class)))
                .thenReturn(new ActorEvent().toView());
        com.holzyn.actor.shared.dto.agent.ActionPlanView plan = com.holzyn.actor.testsupport.ViewFixtures.plan()
                .planId(200L).characterId(65L).triggerType("initiative").status("done")
                .actionJson("{\"reason\":\"契约快到期了\",\"_initiative\":{\"kind\":\"contract\","
                        + "\"npcRef\":\"npc:65\",\"playerRef\":\"npc:77\",\"destination\":\"A\","
                        + "\"factKey\":\"contract:1\",\"causeEventId\":10}}")
                .build();

        service.onAuthorityArrived(plan);

        ArgumentCaptor<EventSpec> spec = ArgumentCaptor.forClass(EventSpec.class);
        verify(eventBus).publish(eq(9L), eq(1L), spec.capture());
        assertEquals(3L, spec.getValue().getGameHour());
        assertEquals(10L, spec.getValue().getCauseEventId());
    }

    @Test
    @DisplayName("Authority 到达优先用计划扫描时刻，避免 tick 拨钟前的时间错位")
    void authorityArrivalPrefersPlanScanTime() {
        ActorCharacter creditor = character(65L, "creditor", "A", null);
        when(characters.findById(65L)).thenReturn(Optional.of(creditor));
        when(eventBus.publish(anyLong(), anyLong(), any(EventSpec.class)))
                .thenReturn(new ActorEvent().toView());
        // createdGameSecond=7200 means 2 o'clock while the world clock reads 12345, which is 3 o'clock, so the plan
        // scan instant takes precedence.
        com.holzyn.actor.shared.dto.agent.ActionPlanView plan = com.holzyn.actor.testsupport.ViewFixtures.plan()
                .planId(201L).characterId(65L).triggerType("initiative").status("done")
                .actionJson("{\"reason\":\"契约快到期了\",\"_initiative\":{\"kind\":\"contract\","
                        + "\"npcRef\":\"npc:65\",\"playerRef\":\"npc:77\",\"destination\":\"A\","
                        + "\"factKey\":\"contract:2\",\"causeEventId\":11,\"createdGameSecond\":7200}}")
                .build();

        service.onAuthorityArrived(plan);

        ArgumentCaptor<EventSpec> spec = ArgumentCaptor.forClass(EventSpec.class);
        verify(eventBus).publish(eq(9L), eq(1L), spec.capture());
        assertEquals(2L, spec.getValue().getGameHour(), "用 _initiative.createdGameSecond/3600");
        assertEquals(11L, spec.getValue().getCauseEventId());
    }

    @Test
    @DisplayName("项目级每小时最多 2 个；第三个候选不发起")
    void capsAtTwoPerHour() {
        ActorCharacter a = character(65L, "a", "B", null);
        ActorCharacter b = character(66L, "b", "B", null);
        ActorCharacter c = character(67L, "c", "B", null);
        when(characters.findById(65L)).thenReturn(Optional.of(a));
        when(characters.findById(66L)).thenReturn(Optional.of(b));
        when(characters.findById(67L)).thenReturn(Optional.of(c));
        when(factQuery.byType(1L, "contract", "active", 200)).thenReturn(List.of(
                fact(3L, "contract", "contract:3", 12L, "{\"parties\":[\"npc:65\",\"npc:77\"]}"),
                fact(4L, "contract", "contract:4", 13L, "{\"parties\":[\"npc:66\",\"npc:77\"]}"),
                fact(5L, "contract", "contract:5", 14L, "{\"parties\":[\"npc:67\",\"npc:77\"]}")));

        int created = service.scan(1L, 100_000L);

        assertEquals(2, created);
        verify(plans, atLeastOnce()).save(any(ActorActionPlan.class));
    }

    @Test
    @DisplayName("开关关闭：零查询、零计划")
    void disabledIsNoop() {
        when(policy.initiativePolicy()).thenReturn(
                new com.holzyn.actor.shared.dto.agent.InitiativePolicy(true, false, 3, 2, 3, true));

        assertEquals(0, service.scan(1L, 100_000L));
        verify(plans, never()).save(any(ActorActionPlan.class));
        verify(factQuery, never()).byType(anyLong(), anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("传闻缠身：NPC 持有关于玩家的 rumor 认知才发起")
    void rumorAboutPlayerCreatesPlan() {
        ActorCharacter npc = character(66L, "gossip", "B", null);
        when(characters.findById(66L)).thenReturn(Optional.of(npc));
        when(characters.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(player, npc));
        com.holzyn.actor.shared.dto.world.WorldFactKnowledgeView row =
                new com.holzyn.actor.shared.dto.world.WorldFactKnowledgeView(
                        1L, 1L, 9L, "npc:66", 0L, null, "rumor", null);
        when(factQuery.knowledgeOf(eq(1L), eq("npc:66"), anyInt())).thenReturn(List.of(row));
        var rumor = fact(9L, "reputation", "reputation:9", 15L,
                "{\"parties\":[\"npc:66\",\"npc:77\"]}");
        when(factQuery.byId(9L)).thenReturn(rumor);

        int created = service.scan(1L, 100_000L);

        assertEquals(1, created);
        ArgumentCaptor<ActorActionPlan> captor = ArgumentCaptor.forClass(ActorActionPlan.class);
        verify(plans).save(captor.capture());
        assertTrue(captor.getValue().getActionJson().contains("\"kind\":\"rumor\""));
        assertTrue(captor.getValue().getActionJson().contains("\"causeEventId\":15"));
        assertEquals("initiative", captor.getValue().getTriggerType());
    }

    @Test
    @DisplayName("同一事实已有 initiative 计划：不重复发起")
    void sameFactDoesNotDuplicatePlan() {
        ActorCharacter creditor = character(65L, "creditor", "B", null);
        when(characters.findById(65L)).thenReturn(Optional.of(creditor));
        when(factQuery.byType(1L, "contract", "active", 200)).thenReturn(List.of(
                fact(3L, "contract", "contract:1", 10L, "{\"parties\":[\"npc:65\",\"npc:77\"]}")));
        ActorActionPlan existing = new ActorActionPlan();
        existing.setCharacterId(65L);
        existing.setTriggerType("initiative");
        existing.setStatus("done");
        existing.setActionJson("\"{\\\"_initiative\\\":{\\\"factKey\\\":\\\"contract:1\\\"}}\"");
        when(plans.findByCharacterIdOrderByIdDesc(65L)).thenReturn(List.of(existing));

        assertEquals(0, service.scan(1L, 100_000L));
        verify(plans, never()).save(any(ActorActionPlan.class));
    }

    @Test
    @DisplayName("已发起事实不占名额：新事实仍可在本小时发起")
    void existingFactDoesNotStarveNewFact() {
        ActorCharacter a = character(65L, "a", "B", null);
        ActorCharacter b = character(66L, "b", "B", null);
        when(characters.findById(65L)).thenReturn(Optional.of(a));
        when(characters.findById(66L)).thenReturn(Optional.of(b));
        when(factQuery.byType(1L, "contract", "active", 200)).thenReturn(List.of(
                fact(3L, "contract", "contract:1", 10L, "{\"parties\":[\"npc:65\",\"npc:77\"]}"),
                fact(4L, "contract", "contract:2", 11L, "{\"parties\":[\"npc:66\",\"npc:77\"]}")));
        ActorActionPlan existing = new ActorActionPlan();
        existing.setCharacterId(65L);
        existing.setTriggerType("initiative");
        existing.setStatus("done");
        existing.setActionJson("{\"_initiative\":{\"factKey\":\"contract:1\"}}");
        when(plans.findByCharacterIdOrderByIdDesc(65L)).thenReturn(List.of(existing));

        assertEquals(1, service.scan(1L, 100_000L));
        ArgumentCaptor<ActorActionPlan> captor = ArgumentCaptor.forClass(ActorActionPlan.class);
        verify(plans).save(captor.capture());
        assertEquals(66L, captor.getValue().getCharacterId());
        assertTrue(captor.getValue().getActionJson().contains("contract:2"));
    }

    @Test
    @DisplayName("久未见面：最近互动超过阈值才发起")
    void absenceBeyondThreshold() {
        ActorCharacter npc = character(65L, "old-friend", "B", null);
        when(characters.findById(65L)).thenReturn(Optional.of(npc));
        ActorCharacterRelation relation = new ActorCharacterRelation();
        relation.setFromRef("npc:65");
        relation.setToRef("npc:77");
        relation.setAffinity(20);
        relation.setTrust(30);
        when(relations.findByProjectId(1L)).thenReturn(List.of(relation));
        ActorEvent last = new ActorEvent();
        last.setId(50L);
        last.setKind("dialog");
        last.setGameHour(0L);
        last.setCharacterIds("npc:65,npc:77");
        when(events.byCharacterRef(1L, 65L, "npc:65")).thenReturn(List.of(last.toView()));

        int created = service.scan(1L, 4 * 86_400L);

        assertEquals(1, created);
        ArgumentCaptor<ActorActionPlan> captor = ArgumentCaptor.forClass(ActorActionPlan.class);
        verify(plans).save(captor.capture());
        assertTrue(captor.getValue().getActionJson().contains("\"kind\":\"absence\""));
        assertTrue(captor.getValue().getActionJson().contains("\"causeEventId\":50"));
    }

    // ==================== M and I integration: item-initiated plans ====================

    @Test
    @DisplayName("M×I：饿了又没吃的 → 发起「断粮」（urgency 3）")
    void hungryWithoutFoodInitiates() {
        wireItems();
        ActorCharacter smith = character(65L, "铁匠", "B", null);
        smith.setOccupation("铁匠");
        when(characters.findById(65L)).thenReturn(Optional.of(smith));
        when(characters.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(player, smith));
        com.holzyn.actor.domain.npc.state.entity.ActorNpcState st =
                new com.holzyn.actor.domain.npc.state.entity.ActorNpcState();
        st.setHunger(20);
        when(states().stateFor(1L, "npc:65")).thenReturn(st);
        when(port().list(1L, "npc:65")).thenReturn(List.of());

        int created = service.scan(1L, 100_000L);

        assertEquals(1, created);
        ArgumentCaptor<ActorActionPlan> captor = ArgumentCaptor.forClass(ActorActionPlan.class);
        verify(plans).save(captor.capture());
        assertTrue(captor.getValue().getActionJson().contains("断粮"));
        assertTrue(captor.getValue().getActionJson().contains("item:food:npc:65"));
    }

    @Test
    @DisplayName("M×I：身上有面包 → 不算断粮，不发起")
    void hungryWithFoodDoesNotInitiate() {
        wireItems();
        ActorCharacter smith = character(65L, "铁匠", "B", null);
        when(characters.findById(65L)).thenReturn(Optional.of(smith));
        when(characters.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(player, smith));
        com.holzyn.actor.domain.npc.state.entity.ActorNpcState st =
                new com.holzyn.actor.domain.npc.state.entity.ActorNpcState();
        st.setHunger(20);
        when(states().stateFor(1L, "npc:65")).thenReturn(st);
        when(port().list(1L, "npc:65")).thenReturn(List.of(
                new com.holzyn.actor.shared.dto.item.ItemView("面包", "面包", "food", 1, 100, 100, null)));

        int created = service.scan(1L, 100_000L);

        assertEquals(0, created);
        verify(plans, never()).save(any(ActorActionPlan.class));
    }

    @Test
    @DisplayName("M×I：吃饭的家伙快断了 → 发起「帮衬一把」（urgency 2）")
    void wornToolInitiates() {
        wireItems();
        when(policy.initiativePolicy()).thenReturn(
                new com.holzyn.actor.shared.dto.agent.InitiativePolicy(true, true, 2, 2, 3, true));
        ActorCharacter smith = character(65L, "铁匠", "B", null);
        when(characters.findById(65L)).thenReturn(Optional.of(smith));
        when(characters.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(player, smith));
        com.holzyn.actor.domain.npc.state.entity.ActorNpcState st =
                new com.holzyn.actor.domain.npc.state.entity.ActorNpcState();
        st.setHunger(90);
        when(states().stateFor(1L, "npc:65")).thenReturn(st);
        when(port().list(1L, "npc:65")).thenReturn(List.of(
                new com.holzyn.actor.shared.dto.item.ItemView("柴刀", "柴刀", "weapon", 1, 100, 20, "hand")));

        int created = service.scan(1L, 100_000L);

        assertEquals(1, created);
        ArgumentCaptor<ActorActionPlan> captor = ArgumentCaptor.forClass(ActorActionPlan.class);
        verify(plans).save(captor.capture());
        assertTrue(captor.getValue().getActionJson().contains("快不能用了"));
        assertTrue(captor.getValue().getActionJson().contains("item:tool:npc:65"));
    }

    @Test
    @DisplayName("M×I：物品域关闭 → 完全不扫物品类发起（关开关=回基线）")
    void itemDisabledSkipsItemTriggers() {
        wireItems();
        com.holzyn.actor.shared.port.item.ItemPolicyPort off =
                mock(com.holzyn.actor.shared.port.item.ItemPolicyPort.class);
        when(off.itemEnabled()).thenReturn(false);
        ReflectionTestUtils.setField(service, "itemPolicyPort", off);
        ActorCharacter smith = character(65L, "铁匠", "B", null);
        when(characters.findByProjectIdAndDeletedOrderByIdAsc(1L, 0)).thenReturn(List.of(player, smith));
        com.holzyn.actor.domain.npc.state.entity.ActorNpcState st =
                new com.holzyn.actor.domain.npc.state.entity.ActorNpcState();
        st.setHunger(5);
        when(states().stateFor(1L, "npc:65")).thenReturn(st);

        int created = service.scan(1L, 100_000L);

        assertEquals(0, created);
        verify(port(), never()).list(anyLong(), anyString());
    }

    /** Wires the three collaborators needed for item-initiated plans: the read port, the switch and the living supplies rules, plus the state facade. */
    private void wireItems() {
        com.holzyn.actor.shared.port.item.InventoryPort inventoryPort =
                mock(com.holzyn.actor.shared.port.item.InventoryPort.class);
        com.holzyn.actor.shared.port.item.ItemQueryPort itemQueryPort =
                mock(com.holzyn.actor.shared.port.item.ItemQueryPort.class);
        when(itemQueryPort.stacksOf(anyLong(), anyString()))
                .thenAnswer(inv -> inventoryPort.list(inv.getArgument(0), inv.getArgument(1)));
        com.holzyn.actor.shared.port.item.ItemPolicyPort itemPolicyPort =
                mock(com.holzyn.actor.shared.port.item.ItemPolicyPort.class);
        when(itemPolicyPort.itemEnabled()).thenReturn(true);
        com.holzyn.actor.domain.npc.state.service.NpcStateService npcStates =
                mock(com.holzyn.actor.domain.npc.state.service.NpcStateService.class);
        npcStatesMock = npcStates;
        ReflectionTestUtils.setField(service, "inventoryPort", inventoryPort);
        ReflectionTestUtils.setField(service, "itemQueryPort", itemQueryPort);
        ReflectionTestUtils.setField(service, "itemPolicyPort", itemPolicyPort);
        ReflectionTestUtils.setField(service, "provisionQueryPort",
                new com.holzyn.actor.domain.item.plugin.ProvisionQueryPortAdapter());
        ReflectionTestUtils.setField(service, "npcStateService",
                com.holzyn.actor.testsupport.ViewFixtures.npcStatePort(npcStates,
                        mock(com.holzyn.actor.domain.npc.state.repository.ActorNpcStateRepository.class)));
    }

    private com.holzyn.actor.shared.port.item.InventoryPort port() {
        return (com.holzyn.actor.shared.port.item.InventoryPort)
                ReflectionTestUtils.getField(service, "inventoryPort");
    }

    private com.holzyn.actor.domain.npc.state.service.NpcStateService states() {
        return npcStatesMock;
    }

    private ActorCharacter character(Long id, String name, String location, String controller) {
        ActorCharacter ch = new ActorCharacter();
        ch.setId(id);
        ch.setProjectId(1L);
        ch.setName(name);
        ch.setLocation(location);
        ch.setDeleted(0);
        if (controller != null) {
            ch.setController(controller);
        }
        return ch;
    }

    private com.holzyn.actor.shared.dto.world.WorldFactView fact(Long id, String type, String key,
                                                           Long sourceEventId, String attributes) {
        return new com.holzyn.actor.shared.dto.world.WorldFactView(id, 1L, type, key, key, null, attributes,
                null, null, "private", "brain", 1, null, 100_000L + 3600L, "active", sourceEventId);
    }
}
