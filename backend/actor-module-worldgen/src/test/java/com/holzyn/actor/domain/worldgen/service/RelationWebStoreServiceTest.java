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

package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.domain.worldgen.dto.RelationSlotDraft;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenRelationSeed;
import com.holzyn.actor.domain.worldgen.entity.ActorWorldgenRelationWeb;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenRelationSeedRepository;
import com.holzyn.actor.domain.worldgen.repository.ActorWorldgenRelationWebRepository;
import com.holzyn.actor.shared.dto.worldgen.RelationEdgeView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Storage contract of the relation web.
 *
 * <p>What has to hold: a retried workflow converges instead of duplicating slots, a filled slot is
 * never reopened, and a malformed edge payload costs the payload rather than the step.</p>
 */
class RelationWebStoreServiceTest {

    private static final long PROJECT = 1L;

    private ActorWorldgenRelationWebRepository webRepository;

    private ActorWorldgenRelationSeedRepository seedRepository;

    private RelationWebStoreService service;

    private final AtomicLong seedIds = new AtomicLong(100L);

    @BeforeEach
    void setUp() {
        webRepository = mock(ActorWorldgenRelationWebRepository.class);
        seedRepository = mock(ActorWorldgenRelationSeedRepository.class);
        service = new RelationWebStoreService(webRepository, seedRepository);

        when(webRepository.findByProjectId(PROJECT)).thenReturn(Optional.empty());
        when(webRepository.save(any())).thenAnswer(invocation -> {
            ActorWorldgenRelationWeb web = invocation.getArgument(0);
            if (web.getId() == null) {
                web.setId(10L);
            }
            return web;
        });
        when(seedRepository.findByProjectIdOrderByRequiredFlagDescIdAsc(PROJECT)).thenReturn(List.of());
        when(seedRepository.save(any())).thenAnswer(invocation -> {
            ActorWorldgenRelationSeed seed = invocation.getArgument(0);
            if (seed.getId() == null) {
                seed.setId(seedIds.getAndIncrement());
            }
            return seed;
        });
    }

    @Test
    @DisplayName("落库：边归一化去重，槽位按草稿落成 PENDING 并带上年龄带")
    void saveWebStoresEdgesAndSlots() {
        int touched = service.saveWeb(PROJECT, 7L, null,
                List.of(new RelationEdgeView("阿桂", "阿福", " sibling ", "兄妹", "同父异母", false),
                        new RelationEdgeView("阿桂", "阿福", "SIBLING", null, null, false)),
                List.of(new RelationSlotDraft(11L, "parent", 0, true, "母亲", "female", 46, 70,
                        "裁缝", null, "北岸老宅巷", "独居", false)));

        assertEquals(1, touched, "同一条边只应留一份，一个槽位只落一行");
        ArgumentCaptor<ActorWorldgenRelationWeb> web = ArgumentCaptor.forClass(ActorWorldgenRelationWeb.class);
        verify(webRepository).save(web.capture());
        assertEquals(RelationWebStoreService.SOURCE_WORKFLOW, web.getValue().getSource(),
                "未指定来源时按工作流来源登记");
        assertEquals(Long.valueOf(7L), web.getValue().getTaskId());
        String edgesJson = web.getValue().getEdgesJson();
        assertEquals(1, edgesJson.split("\"relationCode\"", -1).length - 1,
                "重复边应折叠成一条：" + edgesJson);
        assertTrue(edgesJson.contains("\"SIBLING\""), "码应被归一成大写：" + edgesJson);
        assertTrue(edgesJson.contains("兄妹"), "世界语言文案要保住：" + edgesJson);

        ArgumentCaptor<ActorWorldgenRelationSeed> seed = ArgumentCaptor.forClass(ActorWorldgenRelationSeed.class);
        verify(seedRepository).save(seed.capture());
        assertEquals("PARENT", seed.getValue().getRelationCode(), "小写码应归一");
        assertEquals(ActorWorldgenRelationSeed.STATUS_PENDING, seed.getValue().getStatus());
        assertEquals(46, seed.getValue().getAgeMin().intValue());
        assertEquals(70, seed.getValue().getAgeMax().intValue());
        assertEquals(Boolean.TRUE, seed.getValue().getRequiredFlag());
        assertEquals(Long.valueOf(10L), seed.getValue().getWebId(), "槽位必须挂到刚落库的关系网上");
    }

    @Test
    @DisplayName("重跑：已补位的槽位不被重开，也不重复插入")
    void saveWebKeepsFilledSlot() {
        ActorWorldgenRelationSeed filled = seed(200L, "PARENT", 0, ActorWorldgenRelationSeed.STATUS_FILLED, 33L);
        when(seedRepository.findByProjectIdOrderByRequiredFlagDescIdAsc(PROJECT)).thenReturn(List.of(filled));

        int touched = service.saveWeb(PROJECT, null, RelationWebStoreService.SOURCE_MANUAL, List.of(),
                List.of(new RelationSlotDraft(11L, "PARENT", 0, true, "母亲", null, 46, 70,
                        null, null, null, "独居", false)));

        assertEquals(0, touched, "已补位的槽位既不算新建也不算刷新");
        assertEquals(ActorWorldgenRelationSeed.STATUS_FILLED, filled.getStatus());
        assertEquals(Long.valueOf(33L), filled.getFilledCharacterId());
        assertNull(filled.getDisplayRole(), "已补位槽位的既有内容不得被改写");
        verify(seedRepository, never()).save(any());
    }

    @Test
    @DisplayName("重跑：待补槽位按唯一键就地刷新，不新增一行")
    void saveWebRefreshesPendingSlotInPlace() {
        ActorWorldgenRelationSeed pending = seed(200L, "FRIEND", 0, ActorWorldgenRelationSeed.STATUS_PENDING, null);
        when(seedRepository.findByProjectIdOrderByRequiredFlagDescIdAsc(PROJECT)).thenReturn(List.of(pending));

        int touched = service.saveWeb(PROJECT, null, null, List.of(),
                List.of(new RelationSlotDraft(11L, "FRIEND", 0, false, "旧识", "male", 30, 55,
                        "船工", null, null, "同一条街长大", true)));

        assertEquals(1, touched);
        assertEquals(Long.valueOf(200L), pending.getId(), "刷新应落回同一行");
        assertEquals("旧识", pending.getDisplayRole());
        assertEquals(30, pending.getAgeMin().intValue());
        assertEquals(Boolean.TRUE, pending.getCohabit());
        assertEquals(ActorWorldgenRelationSeed.STATUS_PENDING, pending.getStatus());
    }

    @Test
    @DisplayName("读边：未知码、自环与坏 JSON 都不抛异常，可用的边照样读出来")
    void castEdgesTolerant() {
        when(webRepository.findByProjectId(PROJECT)).thenReturn(Optional.of(
                web("{\"fromName\":\"阿桂\",\"toName\":\"阿福\",\"relationCode\":\"SIBLING\"}")));
        assertTrue(service.castEdgesOf(PROJECT).isEmpty(), "单对象不是数组时按无关系处理");

        when(webRepository.findByProjectId(PROJECT)).thenReturn(Optional.of(
                web("[{\"fromName\":\"阿桂\",\"toName\":\"阿福\",\"relationCode\":\"sibling\"},"
                        + "{\"fromName\":\"阿桂\",\"toName\":\"阿桂\",\"relationCode\":\"FRIEND\"},"
                        + "{\"fromName\":\"阿桂\",\"toName\":\"阿福\",\"relationCode\":\"COUSIN\"}]")));
        List<RelationEdgeView> edges = service.castEdgesOf(PROJECT);
        assertEquals(1, edges.size(), "自环与未知码应被丢弃");
        assertEquals("SIBLING", edges.get(0).relationCode());

        when(webRepository.findByProjectId(PROJECT)).thenReturn(Optional.of(web("not json at all")));
        assertTrue(service.castEdgesOf(PROJECT).isEmpty(), "坏 JSON 不得抛异常");

        when(webRepository.findByProjectId(PROJECT)).thenReturn(Optional.empty());
        assertTrue(service.castEdgesOf(PROJECT).isEmpty(), "没有关系网时返回空列表而不是 null");
    }

    @Test
    @DisplayName("待补列表：按上限截断，上限非正表示不限")
    void pendingSeedsRespectsLimit() {
        List<ActorWorldgenRelationSeed> pending = List.of(
                seed(1L, "PARENT", 0, ActorWorldgenRelationSeed.STATUS_PENDING, null),
                seed(2L, "PARENT", 1, ActorWorldgenRelationSeed.STATUS_PENDING, null),
                seed(3L, "FRIEND", 0, ActorWorldgenRelationSeed.STATUS_PENDING, null));
        when(seedRepository.findByProjectIdAndStatusOrderByRequiredFlagDescIdAsc(
                PROJECT, ActorWorldgenRelationSeed.STATUS_PENDING)).thenReturn(pending);

        assertEquals(2, service.pendingSeeds(PROJECT, 2).size());
        assertEquals(3, service.pendingSeeds(PROJECT, 0).size());
        assertEquals(3, service.pendingSeeds(PROJECT, -5).size());
    }

    @Test
    @DisplayName("状态：只有待补槽位能被补位或放弃，重复调用不改写已定状态")
    void markFilledAndSkippedOnlyFromPending() {
        ActorWorldgenRelationSeed pending = seed(200L, "PARENT", 0, ActorWorldgenRelationSeed.STATUS_PENDING, null);
        when(seedRepository.findByIdAndProjectId(200L, PROJECT)).thenReturn(Optional.of(pending));

        assertTrue(service.markFilled(PROJECT, 200L, 33L));
        assertEquals(ActorWorldgenRelationSeed.STATUS_FILLED, pending.getStatus());
        assertEquals(Long.valueOf(33L), pending.getFilledCharacterId());
        assertFalse(service.markFilled(PROJECT, 200L, 44L), "已补位的槽位不能再补一次");
        assertEquals(Long.valueOf(33L), pending.getFilledCharacterId());
        assertFalse(service.markSkipped(PROJECT, 200L), "已补位的槽位不能被放弃");

        ActorWorldgenRelationSeed other = seed(201L, "FRIEND", 0, ActorWorldgenRelationSeed.STATUS_PENDING, null);
        when(seedRepository.findByIdAndProjectId(201L, PROJECT)).thenReturn(Optional.of(other));
        assertTrue(service.markSkipped(PROJECT, 201L));
        assertEquals(ActorWorldgenRelationSeed.STATUS_SKIPPED, other.getStatus());
        assertNull(other.getFilledCharacterId());

        when(seedRepository.findByIdAndProjectId(9L, PROJECT)).thenReturn(Optional.empty());
        assertFalse(service.markFilled(PROJECT, 9L, 1L), "别的项目的槽位不得被补");
    }

    // ==================== fixtures ====================

    private static ActorWorldgenRelationSeed seed(Long id, String code, int slotIndex, String status, Long filledBy) {
        ActorWorldgenRelationSeed seed = new ActorWorldgenRelationSeed();
        seed.setId(id);
        seed.setProjectId(PROJECT);
        seed.setWebId(10L);
        seed.setAnchorCharacterId(11L);
        seed.setRelationCode(code);
        seed.setSlotIndex(slotIndex);
        seed.setStatus(status);
        seed.setFilledCharacterId(filledBy);
        seed.setRequiredFlag(Boolean.TRUE);
        seed.setCohabit(Boolean.FALSE);
        return seed;
    }

    private static ActorWorldgenRelationWeb web(String edgesJson) {
        ActorWorldgenRelationWeb web = new ActorWorldgenRelationWeb();
        web.setId(10L);
        web.setProjectId(PROJECT);
        web.setEdgesJson(edgesJson);
        web.setSource(RelationWebStoreService.SOURCE_WORKFLOW);
        return web;
    }
}
