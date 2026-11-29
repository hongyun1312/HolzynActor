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

package com.holzyn.actor.domain.npc.plugin;

import com.holzyn.actor.domain.npc.action.entity.ActorActionLog;
import com.holzyn.actor.domain.npc.action.repository.ActorActionLogRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link ActionLogPortAdapter} 写入口判重（D25）单元测试。
 *
 * <p>缺陷现场：同一 tick 里同一角色被写进两三条日志，1157 条里 464 条落在
 * 「同角色同游戏秒」的重复组里，其中大量是完全相同的一句话。重复登记让时间线
 * 变成复读机，也让「今天做了几件事」这类计数虚高。</p>
 */
class ActionLogPortAdapterTest {

    private final ActorActionLogRepository repo = mock(ActorActionLogRepository.class);

    private final ActionLogPortAdapter adapter = new ActionLogPortAdapter(repo);

    /** 既有行：同角色、同一句话、10 秒前写过。 */
    private static ActorActionLog previous(long id, String summary, LocalDateTime at) {
        ActorActionLog row = new ActorActionLog();
        row.setId(id);
        row.setCharacterId(7L);
        row.setSummary(summary);
        row.setLogTime(at);
        return row;
    }

    @Test
    @DisplayName("窗口内同一句话 → 不重复落库，返回既有行 ID")
    void sameSentenceWithinWindowIsDeduped() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 28, 18, 0, 0);
        when(repo.findTop5ByCharacterIdOrderByIdDesc(7L))
                .thenReturn(List.of(previous(101L, "靠在椅背上打盹", now.minusSeconds(10))));

        Long id = adapter.recordActionLog(7L, 900L, "靠在椅背上打盹", "（类型：rest）", "AI", now);

        assertEquals(101L, id, "命中既有日志应返回它的 ID（调用方按成功处理）");
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("空白差异不算不同：首尾/中间空格归一后仍判重")
    void whitespaceIsNormalized() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 28, 18, 0, 0);
        when(repo.findTop5ByCharacterIdOrderByIdDesc(7L))
                .thenReturn(List.of(previous(102L, " 靠在椅背上 打盹 ", now.minusSeconds(3))));

        Long id = adapter.recordActionLog(7L, 900L, "靠在椅背上打盹", null, "AI", now);

        assertEquals(102L, id);
        verify(repo, never()).save(any());
    }

    @Test
    @DisplayName("窗口外同一句话 → 照常落库（真又做了一遍）")
    void sameSentenceOutsideWindowIsKept() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 28, 18, 0, 0);
        when(repo.findTop5ByCharacterIdOrderByIdDesc(7L)).thenReturn(List.of(
                previous(103L, "靠在椅背上打盹",
                        now.minusSeconds(ActionLogPortAdapter.DEDUPE_WINDOW_SECONDS + 1L))));
        when(repo.save(any())).thenAnswer(inv -> {
            ActorActionLog row = inv.getArgument(0);
            row.setId(104L);
            return row;
        });

        Long id = adapter.recordActionLog(7L, 901L, "靠在椅背上打盹", null, "AI", now);

        assertEquals(104L, id, "超窗口的重复应作为新的一次行动落库");
    }

    @Test
    @DisplayName("不同的话（同角色相邻两次）→ 不误吞")
    void differentSentenceIsKept() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 28, 18, 0, 0);
        when(repo.findTop5ByCharacterIdOrderByIdDesc(7L))
                .thenReturn(List.of(previous(105L, "去河边打水", now.minusSeconds(2))));
        when(repo.save(any())).thenAnswer(inv -> {
            ActorActionLog row = inv.getArgument(0);
            row.setId(106L);
            return row;
        });

        Long id = adapter.recordActionLog(7L, 902L, "靠在椅背上打盹", null, "AI", now);

        assertEquals(106L, id);
    }

    @Test
    @DisplayName("判重查询失败 → 放行（降噪不能变成写入阻断）")
    void queryFailureFallsThrough() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 28, 18, 0, 0);
        when(repo.findTop5ByCharacterIdOrderByIdDesc(7L)).thenThrow(new IllegalStateException("db down"));
        when(repo.save(any())).thenAnswer(inv -> {
            ActorActionLog row = inv.getArgument(0);
            row.setId(107L);
            return row;
        });

        Long id = adapter.recordActionLog(7L, 903L, "靠在椅背上打盹", null, "AI", now);

        assertEquals(107L, id, "判重查询异常时必须照常落库");
    }
}
