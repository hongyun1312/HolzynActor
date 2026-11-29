package com.holzyn.actor.domain.growth.space;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 空间 upsert 合并契约回归测试（P6）。
 *
 * <p><b>失败现场</b>：{@code GrowthSpace.rowVersion} 是 {@code @Version} 乐观锁列；upsert 建的是
 * {@code new GrowthSpace()}（rowVersion=0），旧实现只抄 id 就 {@code save}（JPA merge），
 * Hibernate 拿 0 与库里的真实版本比对 → 每人每小时一条
 * {@code StaleObjectStateException: Row was already updated or deleted}，空间候选整片失败，
 * 决策全部退回 programmatic（P6 七日窗口 AI 决策=0）。</p>
 *
 * <p>用例锁住两条：已有行时必须同时抄主键与版本；首次插入时不得改动草稿的身份字段。</p>
 */
class GrowthSpaceMergeIdentityTest {

    @Test
    @DisplayName("已有行：主键与行版本一起抄到草稿（否则 merge 必冲突）")
    void copiesIdAndVersionFromExisting() {
        GrowthSpace existing = new GrowthSpace();
        existing.setId(7L);
        existing.setRowVersion(5L);

        GrowthSpace draft = new GrowthSpace();
        draft.setNpcRef("npc:1");
        draft.setRowVersion(0L);

        GrowthSpaceService.copyMergeIdentity(draft, existing);

        assertEquals(7L, draft.getId(), "必须复用既有行主键（一行一 NPC）");
        assertEquals(5L, draft.getRowVersion(), "必须带上库里当前版本，否则 merge 判 StaleObjectState");
        assertEquals("npc:1", draft.getNpcRef(), "业务字段不受合并身份影响");
    }

    @Test
    @DisplayName("首次插入：草稿身份字段保持原样")
    void leavesDraftUntouchedWhenNoExistingRow() {
        GrowthSpace draft = new GrowthSpace();
        draft.setNpcRef("npc:2");
        draft.setRowVersion(0L);

        GrowthSpaceService.copyMergeIdentity(draft, null);

        assertEquals(null, draft.getId());
        assertEquals(0L, draft.getRowVersion());
    }
}
