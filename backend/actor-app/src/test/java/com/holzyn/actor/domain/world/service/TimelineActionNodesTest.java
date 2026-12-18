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

package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.domain.world.repository.ActorEventRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.shared.port.character.ActionLogPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.dialogue.DialoguePort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.testsupport.ViewFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Assertions on action node de-duplication, so that one action enters the chronicle only once.
 *
 * Three things are pinned down: plans for engine internal phases, namely stimulus, stimulus_resume and effect, never
 * reach the user timeline; for one action the plan and the event collapse into the event alone and the plan's execution
 * log no longer crowds it out; and same named actions far apart in time are each kept, because de-duplication must not
 * swallow an action that really happened again.
 */
class TimelineActionNodesTest {

    private static final Long PROJECT_ID = 7L;

    private static final Long CHARACTER_ID = 3L;

    private static final String ROLE_NAME = "铁叔";

    private static final String ACTION_TEXT = "去码头领泊位号";

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 3, 19, 15, 2);

    private ActorEventRepository eventRepository;
    private ActionPlanPort actionPlanPort;
    private ActionLogPort actionLogPort;
    private TimelineService service;

    @BeforeEach
    void setUp() {
        eventRepository = Mockito.mock(ActorEventRepository.class);
        ProjectPort projectPort = Mockito.mock(ProjectPort.class);
        Mockito.when(projectPort.existsForUser(Mockito.anyLong(), Mockito.anyLong())).thenReturn(true);
        CharacterQueryPort characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        Mockito.when(characterQueryPort.profilesOfProject(PROJECT_ID))
                .thenReturn(List.of(ViewFixtures.npc(CHARACTER_ID, ROLE_NAME)));
        Mockito.when(characterQueryPort.profileOf(CHARACTER_ID))
                .thenReturn(ViewFixtures.npc(CHARACTER_ID, ROLE_NAME));
        actionPlanPort = Mockito.mock(ActionPlanPort.class);
        actionLogPort = Mockito.mock(ActionLogPort.class);
        Mockito.when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID)).thenReturn(List.of());
        service = new TimelineService(
                eventRepository,
                projectPort,
                characterQueryPort,
                Mockito.mock(DialoguePort.class),
                actionPlanPort,
                actionLogPort,
                Mockito.mock(MemoryPort.class),
                Mockito.mock(ActorWorldClockRepository.class),
                Mockito.mock(ActorWorldSettingRepository.class),
                Mockito.mock(PromptCatalog.class),
                Mockito.mock(org.springframework.beans.factory.ObjectProvider.class),
                Mockito.mock(AiGateway.class),
                Mockito.mock(UsageMeter.class),
                Mockito.mock(TraceContextPort.class),
                Mockito.mock(IdentityPort.class),
                Mockito.mock(WorldEventPublishPort.class),
                new ObjectMapper());
    }

    /** Builds an action event whose title reads like "Tie Shu: collect the berth number at the dock". */
    private void stubActionEvent(long eventId, LocalDateTime at, String suffix) {
        ActorEvent e = new ActorEvent();
        e.setId(eventId);
        e.setProjectId(PROJECT_ID);
        e.setKind("action");
        e.setTitle(ROLE_NAME + "：" + ACTION_TEXT + suffix);
        e.setContent(ACTION_TEXT + "（目标：码头）\n理由：领了泊位号才好卸货。");
        e.setSource("action");
        e.setCharacterId(CHARACTER_ID);
        e.setCreatedAt(at);
        Mockito.when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID)).thenReturn(List.of(e));
    }

    /** The action description carried by a plan node, taken from the action field of action_json. */
    private static String actionJson() {
        return "{\"action\":\"" + ACTION_TEXT + "\",\"reason\":\"领了泊位号才好卸货。\"}";
    }

    @Test
    @DisplayName("内部执行阶段（stimulus / stimulus_resume）的计划不上时间线，其执行日志也不上")
    void internalStagePlansAreHidden() {
        Mockito.when(actionPlanPort.plansOfCharacters(List.of(CHARACTER_ID))).thenReturn(List.of(
                ViewFixtures.plan().planId(100L).characterId(CHARACTER_ID).actionJson(actionJson())
                        .triggerType("stimulus").plannedTime(BASE).createdAt(BASE).build(),
                ViewFixtures.plan().planId(101L).characterId(CHARACTER_ID).actionJson(actionJson())
                        .triggerType("stimulus_resume").plannedTime(BASE.plusSeconds(5)).createdAt(BASE).build()));
        Mockito.when(actionLogPort.logsOfCharacters(List.of(CHARACTER_ID))).thenReturn(List.of(
                ViewFixtures.log().logId(900L).characterId(CHARACTER_ID).planId(100L)
                        .logTime(BASE).summary(ACTION_TEXT).build()));

        List<Map<String, Object>> nodes = service.aggregate(PROJECT_ID, null, null, null, null);

        assertTrue(nodes.isEmpty(), "内部阶段计划与它的执行日志都不该出现在编年史上");
    }

    @Test
    @DisplayName("同一动作的「计划 + 事件」只留事件一条，计划执行日志一并跳过")
    void planDuplicatingEventIsDropped() {
        stubActionEvent(19807L, BASE.plusNanos(55_000_000L), "");
        Mockito.when(actionPlanPort.plansOfCharacters(List.of(CHARACTER_ID))).thenReturn(List.of(
                ViewFixtures.plan().planId(1490L).characterId(CHARACTER_ID).actionJson(actionJson())
                        .triggerType("engine_tick").plannedTime(BASE).createdAt(BASE).build()));
        Mockito.when(actionLogPort.logsOfCharacters(List.of(CHARACTER_ID))).thenReturn(List.of(
                ViewFixtures.log().logId(901L).characterId(CHARACTER_ID).planId(1490L)
                        .logTime(BASE).summary(ACTION_TEXT).build()));

        List<Map<String, Object>> nodes = service.aggregate(PROJECT_ID, null, null, null, null);

        assertEquals(1, nodes.size(), "一次行动只该留一条节点，实际：" + nodes);
        assertEquals("event-19807", nodes.get(0).get("key"));
    }

    @Test
    @DisplayName("事件标题带「（未成）」时仍能认成同一件事")
    void failedActionSuffixStillMatches() {
        stubActionEvent(19808L, BASE, "（未成）");
        Mockito.when(actionPlanPort.plansOfCharacters(List.of(CHARACTER_ID))).thenReturn(List.of(
                ViewFixtures.plan().planId(1491L).characterId(CHARACTER_ID).actionJson(actionJson())
                        .triggerType("engine_tick").plannedTime(BASE).createdAt(BASE).build()));

        List<Map<String, Object>> nodes = service.aggregate(PROJECT_ID, null, null, null, null);

        assertEquals(1, nodes.size(), "成败后缀不该让同一动作变成两条");
        assertEquals("event-19808", nodes.get(0).get("key"));
    }

    @Test
    @DisplayName("相隔较久的同名行动各自保留（去重不吞真实的二次行动）")
    void repeatedActionLaterIsKept() {
        stubActionEvent(19809L, BASE, "");
        Mockito.when(actionPlanPort.plansOfCharacters(List.of(CHARACTER_ID))).thenReturn(List.of(
                ViewFixtures.plan().planId(1492L).characterId(CHARACTER_ID).actionJson(actionJson())
                        .triggerType("engine_tick").plannedTime(BASE.plusHours(2)).createdAt(BASE.plusHours(2)).build()));

        List<Map<String, Object>> nodes = service.aggregate(PROJECT_ID, null, null, null, null);

        assertEquals(2, nodes.size(), "两小时后的同名行动是另一件事，必须保留：" + nodes);
    }

    @Test
    @DisplayName("没有事件时计划照常上轴（计划是唯一记录）")
    void planAloneIsShown() {
        Mockito.when(actionPlanPort.plansOfCharacters(List.of(CHARACTER_ID))).thenReturn(List.of(
                ViewFixtures.plan().planId(1493L).characterId(CHARACTER_ID).actionJson(actionJson())
                        .triggerType("engine_tick").plannedTime(BASE).createdAt(BASE).build()));

        List<Map<String, Object>> nodes = service.aggregate(PROJECT_ID, null, null, null, null);

        assertEquals(1, nodes.size());
        assertEquals("plan-1493", nodes.get(0).get("key"));
    }

    /** Builds an action event that carries a game hour, used for the hour folding assertions. */
    private ActorEvent actionEvent(long eventId, long gameHour, String actionText, LocalDateTime at) {
        ActorEvent e = new ActorEvent();
        e.setId(eventId);
        e.setProjectId(PROJECT_ID);
        e.setKind("action");
        e.setTitle(ROLE_NAME + "：" + actionText);
        e.setContent(actionText);
        e.setSource("action");
        e.setCharacterId(CHARACTER_ID);
        e.setGameHour(gameHour);
        e.setCreatedAt(at);
        return e;
    }

    @Test
    @DisplayName("同一角色同一小时里的重排只留最终一条，并注明重排次数")
    void repeatedPlansInSameHourAreFolded() {
        long hour = 9065247L;
        Mockito.when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID)).thenReturn(List.of(
                actionEvent(20001L, hour, "迎上潮生和阿蘅，先问她爹回港顺不顺", BASE),
                actionEvent(20002L, hour, "迎上潮生和阿蘅，先问她爹这趟出海顺不顺，顺带打听鱼情", BASE.plusMinutes(3))));

        List<Map<String, Object>> nodes = service.aggregate(PROJECT_ID, null, null, null, null);

        assertEquals(1, nodes.size(), "同一小时同一件事的重排只该留一条：" + nodes);
        assertEquals("event-20002", nodes.get(0).get("key"), "应保留最终态（时间更晚的那条）");
        assertTrue(String.valueOf(nodes.get(0).get("text")).contains("另有 1 次重排"),
                "折叠后要注明同小时还重排过几次：" + nodes.get(0).get("text"));
    }

    @Test
    @DisplayName("同一小时里真的不同的两件事都保留（折叠不能吞掉不同动作）")
    void distinctActionsInSameHourAreKept() {
        long hour = 9065248L;
        Mockito.when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID)).thenReturn(List.of(
                actionEvent(20003L, hour, "觅食充饥", BASE),
                actionEvent(20004L, hour, "寻水饮用", BASE.plusMinutes(5))));

        List<Map<String, Object>> nodes = service.aggregate(PROJECT_ID, null, null, null, null);

        assertEquals(2, nodes.size(), "觅食与寻水是两件事，不能被折叠吃掉：" + nodes);
    }

    @Test
    @DisplayName("跨游戏小时的同名行动各自保留")
    void sameActionInDifferentHoursAreKept() {
        Mockito.when(eventRepository.findByProjectIdOrderByIdDesc(PROJECT_ID)).thenReturn(List.of(
                actionEvent(20005L, 9065247L, "觅食充饥", BASE),
                actionEvent(20006L, 9065248L, "觅食充饥", BASE.plusHours(1))));

        List<Map<String, Object>> nodes = service.aggregate(PROJECT_ID, null, null, null, null);

        assertEquals(2, nodes.size(), "下一个小时再吃一次是另一条记录：" + nodes);
    }
}
