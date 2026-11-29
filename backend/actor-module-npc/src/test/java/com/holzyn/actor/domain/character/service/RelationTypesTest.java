package com.holzyn.actor.domain.character.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 关系类型展示归一单测（D3：消除「亲密的陌生人」）。
 *
 * <p>背景：{@code relation_type}（自由文本，缺失落「未知关系」）与 {@code relation_state}
 * （状态机枚举，按好感/信任算出）各写各的，世界 A 实测 48 条「未知关系 + intimate」，
 * 关系页并排渲染就成了自相矛盾的两行。修法是在<b>读侧</b>按当前状态派生类型——类型缺失是事实，
 * 不该被改写成库里的假类型（状态一漂移就会变成陈旧标签）。</p>
 */
class RelationTypesTest {

    @Test
    @DisplayName("有真实类型：原样返回，不被状态覆盖")
    void keepsRealType() {
        assertEquals("师徒", RelationTypes.display("师徒", "intimate"));
        assertEquals("宗亲", RelationTypes.display(" 宗亲 ", "stranger"));
    }

    @Test
    @DisplayName("类型缺失：按状态派生一个说得通的类型（不再写「未知关系」）")
    void derivesFromState() {
        assertEquals("关系亲近", RelationTypes.display(null, "intimate"));
        assertEquals("交好", RelationTypes.display("", "friend"));
        assertEquals("相识", RelationTypes.display("未知关系", "acquaintance"));
        assertEquals("尚无往来", RelationTypes.display("未知", "stranger"));
        assertEquals("暗中较劲", RelationTypes.display("未标注", "rival"));
        assertEquals("有嫌隙", RelationTypes.display("?", "hostile"));
    }

    @Test
    @DisplayName("类型与状态都缺失：仍是「未知关系」，但不会凭空编造")
    void fallsBackWhenBothMissing() {
        assertEquals("未知关系", RelationTypes.display(null, null));
        assertEquals("未知关系", RelationTypes.display("  ", "  "));
        assertEquals("未知关系", RelationTypes.display("未知关系", "已故"));
    }

    @Test
    @DisplayName("状态大小写/空白容错")
    void stateIsCaseInsensitive() {
        assertEquals("关系亲近", RelationTypes.display(null, " INTIMATE "));
        assertNull(RelationTypes.fromState("nope"));
    }

    @Test
    @DisplayName("哨兵值判定：空/未知关系/未标注 都算「没写类型」")
    void unspecifiedSentinels() {
        assertTrue(RelationTypes.isUnspecified(null));
        assertTrue(RelationTypes.isUnspecified("未知关系"));
        assertTrue(RelationTypes.isUnspecified("未注明"));
        assertFalse(RelationTypes.isUnspecified("师徒"));
    }
}
