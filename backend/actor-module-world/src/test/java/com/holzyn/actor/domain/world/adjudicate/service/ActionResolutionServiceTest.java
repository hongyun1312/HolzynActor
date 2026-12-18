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

package com.holzyn.actor.domain.world.adjudicate.service;

import com.holzyn.actor.domain.world.adjudicate.model.ActionIntent;
import com.holzyn.actor.domain.world.adjudicate.model.ActionVerdict;
import com.holzyn.actor.domain.world.adjudicate.model.EffectOp;
import com.holzyn.actor.domain.world.adjudicate.model.IntentKind;
import com.holzyn.actor.domain.world.adjudicate.model.Verdict;
import com.holzyn.actor.domain.world.effect.model.EffectApplyException;
import com.holzyn.actor.domain.world.effect.model.EffectReport;
import com.holzyn.actor.domain.world.effect.model.EffectResult;
import com.holzyn.actor.domain.world.effect.service.EffectApplier;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.agent.ActionPlanView;
import com.holzyn.actor.shared.dto.agent.ActionResolved;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.port.agent.ActionExecutionPort;
import com.holzyn.actor.shared.port.character.ActionPlanCommandPort;
import com.holzyn.actor.shared.port.agent.ActionPlanPort;
import com.holzyn.actor.shared.port.agent.ActionResolutionPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 行动结论的唯一出口（P4）：三列写一次、失败路径世界侧收口、效果跳过要降级、结论要回送。
 *
 * <p>这一组用例守护的是路线图 B-08 的那条边界：同一条行动只能有一个结论写者，
 * 而且「计划写着 success」必须等于「效果真的落了」。</p>
 */
class ActionResolutionServiceTest {

    private static final long PROJECT_ID = 1L;

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private ActionResolutionService service;
    private ActionPlanPort actionPlanPort;
    private ActionPlanCommandPort planCommand;
    private CharacterQueryPort characterQuery;
    private ActionExecutionPort executionPort;
    private EffectApplier effectApplier;
    private WorldEventPublishPort eventPort;
    private ActionResolutionPort resolutionPort;

    @BeforeEach
    void setUp() {
        actionPlanPort = mock(ActionPlanPort.class);
        planCommand = mock(ActionPlanCommandPort.class);
        characterQuery = mock(CharacterQueryPort.class);
        executionPort = mock(ActionExecutionPort.class);
        effectApplier = mock(EffectApplier.class);
        eventPort = mock(WorldEventPublishPort.class);
        resolutionPort = mock(ActionResolutionPort.class);

        CharacterProfileView actor = new CharacterProfileView(10L, "阿禾", null, null, null, null,
                null, null, 2, false, null, null, "special", "集市", 9L, null, null, null,
                false, false, PROJECT_ID);
        when(characterQuery.profileOf(10L)).thenReturn(actor);
        when(executionPort.available()).thenReturn(true);
        // 执行后回读：行动本体走到 done，并挂上了行动事件
        when(actionPlanPort.actionPlanOf(7L)).thenReturn(donePlan(300L));

        WorldClockService clock = mock(WorldClockService.class);
        when(clock.currentEngineGameSecond(PROJECT_ID)).thenReturn(1000L);

        service = new ActionResolutionService(actionPlanPort, planCommand, characterQuery, clock,
                eventPort, provider(null), provider(executionPort), provider(effectApplier),
                provider(resolutionPort));
    }

    // ==================== 失败路径 ====================

    @Test
    @DisplayName("FAIL：写结论 + 发「未成」事件 + 取消计划，且不执行行动本体")
    void failWritesConclusionPublishesEventAndCancels() {
        ActionVerdict verdict = ActionVerdict.fail("R-TRAVEL-01", "ROUTE_BLOCKED", "路被封住了。");

        ActionResolved resolved = service.conclude(plannedPlan(), intent(), verdict);

        verify(planCommand).recordVerdict(eq(7L), eq("fail"), eq("ROUTE_BLOCKED"), eq("[]"));
        verify(planCommand).markCancelled(7L, "ROUTE_BLOCKED");
        verify(executionPort, never()).executeById(anyLong());
        assertNotNull(resolved);
        assertTrue(resolved.failed());
        assertEquals("ROUTE_BLOCKED", resolved.reasonCode());
        assertEquals("TRADE", resolved.intentKind());
        assertEquals(1000L, resolved.gameSecond());

        ArgumentCaptor<WorldEventCommand> captor = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(eventPort).publish(any(), eq(PROJECT_ID), captor.capture());
        WorldEventCommand command = captor.getValue();
        assertEquals("action", command.kind());
        assertEquals("adjudication", command.source(), "「未成」事件必须由世界侧发布");
        assertEquals("plan:7:verdict", command.sourceKey());
        assertEquals("location", command.visibility());
        assertTrue(command.title().endsWith("（未成）"));
        // 原因码只走 payload（排障用），正文必须是给人读的话：实测正文里的
        // 「原因：TARGET_NOT_FOUND」会原样出现在编年史与时间线上，是最直接的出戏来源
        assertFalse(command.content().contains("ROUTE_BLOCKED"), "原因码不得进正文：" + command.content());
        assertTrue(command.payloadJson().contains("ROUTE_BLOCKED"), "原因码必须留在 payload 里可追溯");
    }

    @Test
    @DisplayName("FAIL：没有可读动作文本时标题仍然是「这趟没能成行」，绝不用 JSON 当标题")
    void failWithoutActionTextUsesFallbackTitle() {
        service.conclude(plannedPlan(), intent(""), ActionVerdict.fail("R-01", "NO_TEXT", "没成。"));

        ArgumentCaptor<WorldEventCommand> captor = ArgumentCaptor.forClass(WorldEventCommand.class);
        verify(eventPort).publish(any(), eq(PROJECT_ID), captor.capture());
        assertTrue(captor.getValue().title().contains("这趟没能成行"));
    }

    // ==================== 可执行路径 ====================

    @Test
    @DisplayName("SUCCESS 无效果：执行本体一次 + 结论 success/OK/[]")
    void successWithoutEffects() {
        ActionResolved resolved = service.conclude(plannedPlan(), intent(),
                ActionVerdict.success("R-DEFAULT"));

        verify(executionPort).executeById(7L);
        verify(planCommand).recordVerdict(eq(7L), eq("success"), eq("OK"), eq("[]"));
        verify(effectApplier, never()).applyWithReport(any(), any());
        assertTrue(resolved.succeeded());
        assertEquals(300L, resolved.eventId(), "结论带上行动事件 id（供角色侧对账）");
    }

    @Test
    @DisplayName("SUCCESS + 效果全落：effects_json 带逐条结果，结论 success")
    void successWithAppliedEffects() {
        when(effectApplier.applyWithReport(any(), any())).thenReturn(report(
                EffectResult.applied(0, "inventory.consume", null, null)));

        ActionResolved resolved = service.conclude(plannedPlan(), intent(),
                ActionVerdict.success("R-REST-01", List.of(consumeOp())));

        verify(effectApplier).applyWithReport(any(), any());
        ArgumentCaptor<String> effectsJson = ArgumentCaptor.forClass(String.class);
        verify(planCommand).recordVerdict(eq(7L), eq("success"), eq("OK"), effectsJson.capture());
        JsonNode json = MAPPER.readTree(effectsJson.getValue());
        assertEquals("applied", json.path("results").get(0).path("status").asText());
        assertEquals(1, json.path("applied").asInt());
        assertEquals(0, json.path("skipped").asInt());
        assertEquals(1, resolved.appliedEffects());
    }

    @Test
    @DisplayName("效果全部被跳过：结论降级 partial + EFFECTS_SKIPPED（绝不写 success）")
    void skippedEffectsDowngradeToPartial() {
        when(effectApplier.applyWithReport(any(), any())).thenReturn(report(
                EffectResult.skipped(0, "inventory.consume", "InventoryPort 未装配")));

        ActionResolved resolved = service.conclude(plannedPlan(), intent(),
                ActionVerdict.success("R-REST-01", List.of(consumeOp())));

        verify(planCommand).recordVerdict(eq(7L), eq("partial"), eq("EFFECTS_SKIPPED"), anyString());
        assertFalse(resolved.succeeded());
        assertEquals("EFFECTS_SKIPPED", resolved.reasonCode());
        assertEquals(0, resolved.appliedEffects());
        assertEquals(1, resolved.skippedEffects());
    }

    @Test
    @DisplayName("效果部分落地：结论降级 partial + EFFECTS_PARTIAL")
    void partiallyAppliedEffectsDowngradeToPartial() {
        when(effectApplier.applyWithReport(any(), any())).thenReturn(report(
                EffectResult.applied(0, "inventory.transfer", null, null),
                EffectResult.disabled(1, "market.trade", "市场未启用")));

        ActionResolved resolved = service.conclude(plannedPlan(), intent(),
                ActionVerdict.success("R-TRADE-01", List.of(consumeOp(), consumeOp())));

        verify(planCommand).recordVerdict(eq(7L), eq("partial"), eq("EFFECTS_PARTIAL"), anyString());
        assertEquals(1, resolved.appliedEffects());
        assertEquals(1, resolved.skippedEffects());
    }

    @Test
    @DisplayName("行动本体没走到 done：效果不落，结论降级 partial + ACTION_NOT_DONE")
    void bodyNotDoneSkipsEffects() {
        when(actionPlanPort.actionPlanOf(7L)).thenReturn(new ActionPlanView(7L, 10L,
                "{\"action\":\"去码头\"}", "manual", "cancelled", null, null, null));

        ActionResolved resolved = service.conclude(plannedPlan(), intent(),
                ActionVerdict.success("R-DEFAULT", List.of(consumeOp())));

        verify(effectApplier, never()).applyWithReport(any(), any());
        verify(planCommand).recordVerdict(eq(7L), eq("partial"), eq("ACTION_NOT_DONE"), anyString());
        assertEquals("ACTION_NOT_DONE", resolved.reasonCode());
    }

    @Test
    @DisplayName("效果域未装配：结论降级 partial + EFFECTS_UNAVAILABLE（旧口径的假成功就在这里）")
    void missingEffectApplierDowngrades() {
        service = new ActionResolutionService(actionPlanPort, planCommand, characterQuery,
                clockStub(), eventPort, provider(null), provider(executionPort), provider(null),
                provider(resolutionPort));

        ActionResolved resolved = service.conclude(plannedPlan(), intent(),
                ActionVerdict.success("R-REST-01", List.of(consumeOp())));

        verify(planCommand).recordVerdict(eq(7L), eq("partial"), eq("EFFECTS_UNAVAILABLE"), anyString());
        assertEquals(0, resolved.appliedEffects());
    }

    @Test
    @DisplayName("行动执行侧未装配：不假装执行过，结论降级 partial + EXECUTOR_UNAVAILABLE")
    void missingExecutorDowngrades() {
        service = new ActionResolutionService(actionPlanPort, planCommand, characterQuery,
                clockStub(), eventPort, provider(null), provider(null), provider(effectApplier),
                provider(resolutionPort));

        ActionResolved resolved = service.conclude(plannedPlan(), intent(),
                ActionVerdict.success("R-REST-01", List.of(consumeOp())));

        verify(planCommand).recordVerdict(eq(7L), eq("partial"), eq("EXECUTOR_UNAVAILABLE"), anyString());
        assertEquals("EXECUTOR_UNAVAILABLE", resolved.reasonCode());
        verify(effectApplier, never()).applyWithReport(any(), any());
    }

    @Test
    @DisplayName("效果整批抛错：异常上抛（调用方用新事务收口），本方法不再写结论")
    void effectFailurePropagates() {
        when(effectApplier.applyWithReport(any(), any()))
                .thenThrow(new EffectApplyException(0, "inventory.consume", new IllegalStateException("boom")));

        assertThrows(EffectApplyException.class, () -> service.conclude(plannedPlan(), intent(),
                ActionVerdict.success("R-REST-01", List.of(consumeOp()))));
        verify(planCommand, never()).recordVerdict(anyLong(), anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("效果失败收口：取消计划 + 结论 fail/EFFECT_FAILED:{i}，不写三列、不发事件")
    void effectFailureConclusion() {
        ActionResolved resolved = service.concludeEffectFailure(plannedPlan(), intent(),
                ActionVerdict.success("R-REST-01", List.of(consumeOp())), 1);

        verify(planCommand).markCancelled(7L, "EFFECT_FAILED:1");
        verify(planCommand, never()).recordVerdict(anyLong(), anyString(), anyString(), anyString());
        verifyNoInteractions(eventPort);
        assertNotNull(resolved);
        assertTrue(resolved.failed());
        assertEquals("EFFECT_FAILED:1", resolved.reasonCode());
    }

    // ==================== 结论回送 ====================

    @Test
    @DisplayName("结论回送：端口收到同一份结论；端口抛异常不冒泡（世界变更不回滚）")
    void notifyResolvedSwallowsFailures() {
        ActionResolved resolved = service.conclude(plannedPlan(), intent(), ActionVerdict.success("R-DEFAULT"));
        service.notifyResolved(resolved);
        verify(resolutionPort).onActionResolved(resolved);

        org.mockito.Mockito.doThrow(new IllegalStateException("memory down"))
                .when(resolutionPort).onActionResolved(any());
        service.notifyResolved(resolved);
    }

    @Test
    @DisplayName("角色/项目解析不出来：只写结论，不回送、不发事件")
    void missingActorStillWritesConclusion() {
        when(characterQuery.profileOf(10L)).thenReturn(null);

        ActionResolved resolved = service.conclude(plannedPlan(), intent(), ActionVerdict.success("R-DEFAULT"));

        assertNull(resolved);
        verify(planCommand).recordVerdict(eq(7L), eq("success"), eq("OK"), anyString());
        verifyNoInteractions(eventPort);
    }

    // ==================== 夹具 ====================

    private static ActionPlanView plannedPlan() {
        return new ActionPlanView(7L, 10L,
                "{\"type\":\"start_action\",\"action\":\"去米行买两袋面粉\",\"target\":\"码头\"}",
                "manual", "planned", null, null, null);
    }

    private static ActionPlanView donePlan(Long eventId) {
        return new ActionPlanView(7L, 10L,
                "{\"type\":\"start_action\",\"action\":\"去米行买两袋面粉\",\"target\":\"码头\"}",
                "manual", "done", null, eventId, null);
    }

    private static ActionIntent intent() {
        return intent("去米行买两袋面粉");
    }

    private static ActionIntent intent(String actionText) {
        JsonNode decision = MAPPER.createObjectNode().put("action", actionText);
        return new ActionIntent(IntentKind.TRADE, "start_action", actionText, "码头", 3, decision);
    }

    private static EffectOp consumeOp() {
        return new EffectOp("inventory.consume", MAPPER.createObjectNode().put("itemKey", "bread"), null);
    }

    private static EffectReport report(EffectResult... results) {
        return new EffectReport(List.of(results));
    }

    private static WorldClockService clockStub() {
        WorldClockService clock = mock(WorldClockService.class);
        when(clock.currentEngineGameSecond(PROJECT_ID)).thenReturn(1000L);
        return clock;
    }

    /** 简易 ObjectProvider（只打桩 getIfAvailable；其它方法不用）。 */
    @SuppressWarnings("unchecked")
    private static <T> ObjectProvider<T> provider(T value) {
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(value);
        return provider;
    }
}
