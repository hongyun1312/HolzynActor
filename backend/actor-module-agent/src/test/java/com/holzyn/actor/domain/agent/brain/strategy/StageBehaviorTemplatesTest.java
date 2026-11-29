package com.holzyn.actor.domain.agent.brain.strategy;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * StageBehaviorTemplates 发育阶段行为候选池单元测试（O6 发育演化）。
 * <p>验证：受限阶段判定语义（未成年+老年，INFANT 归链外状态机、成年能力全开放）、
 * 时段判定边界（晨/昼/昏/夜小时窗）、候选池覆盖（5 受限阶段 × 4 时段恒非空且文本
 * 非空）、actionType 合法键、随机选取确定性（同 seed 同结果）、非受限阶段无候选。</p>
 * <p><b> 口径</b>：阶段入参从 growth 的 {@code GrowthStage} 枚举改为<b>阶段码字符串</b>
 * （{@code CharacterProfileView.stage()} 的形状）——本类只认「哪几个码按阶段限制行为」，
 * 阶段的中文名由调用方（经 {@code GrowthCompliancePort.stageInfo}）给，故 {@code pick}
 * 多一个 label 入参。</p>
 */
class StageBehaviorTemplatesTest {

    // ==================== 受限阶段判定 ====================

    @Test
    void restrictedStagesCoversMinorAndElder() {
        List<String> restricted = StageBehaviorTemplates.restrictedStageCodes();
        assertTrue(restricted.contains("TODDLER"), "幼儿受限");
        assertTrue(restricted.contains("CHILD"), "学龄受限");
        assertTrue(restricted.contains("ADOLESCENT"), "青少年受限");
        assertTrue(restricted.contains("ELDER"), "老年受限");
        assertTrue(restricted.contains("ANCIENT"), "耄耋受限");
        assertFalse(restricted.contains("INFANT"), "婴儿由链外状态机接管");
        assertFalse(restricted.contains("YOUTH"), "青年能力全开放");
        assertFalse(restricted.contains("PRIME"), "壮年能力全开放");
        assertFalse(restricted.contains("MIDDLE"), "中年能力全开放");
        assertFalse(restricted.contains("DECEASED"), "已故退出运行");
        assertFalse(StageBehaviorTemplates.isRestricted(null), "null 阶段不适用");
        assertFalse(StageBehaviorTemplates.isRestricted(""), "空阶段不适用");
        assertTrue(StageBehaviorTemplates.isRestricted(" child "), "大小写/空白不敏感");
    }

    // ==================== 时段判定 ====================

    @Test
    void periodOfHourWindows() {
        assertEquals(StageBehaviorTemplates.PERIOD_NIGHT, StageBehaviorTemplates.periodOf(0), "0 点=夜");
        assertEquals(StageBehaviorTemplates.PERIOD_DAWN, StageBehaviorTemplates.periodOf(5), "5 点=晨");
        assertEquals(StageBehaviorTemplates.PERIOD_DAWN, StageBehaviorTemplates.periodOf(8), "8 点=晨");
        assertEquals(StageBehaviorTemplates.PERIOD_DAY, StageBehaviorTemplates.periodOf(9), "9 点=昼");
        assertEquals(StageBehaviorTemplates.PERIOD_DAY, StageBehaviorTemplates.periodOf(16), "16 点=昼");
        assertEquals(StageBehaviorTemplates.PERIOD_DUSK, StageBehaviorTemplates.periodOf(17), "17 点=昏");
        assertEquals(StageBehaviorTemplates.PERIOD_DUSK, StageBehaviorTemplates.periodOf(20), "20 点=昏");
        assertEquals(StageBehaviorTemplates.PERIOD_NIGHT, StageBehaviorTemplates.periodOf(21), "21 点=夜");
        assertEquals(StageBehaviorTemplates.PERIOD_NIGHT, StageBehaviorTemplates.periodOf(23), "23 点=夜");
        assertEquals(StageBehaviorTemplates.PERIOD_NIGHT, StageBehaviorTemplates.periodOf(-1), "负数取模=夜");
        assertEquals(StageBehaviorTemplates.PERIOD_DAY, StageBehaviorTemplates.periodOf(24 + 12), "超界取模=昼");
    }

    @Test
    void periodLabelMapsChinese() {
        assertEquals("清晨", StageBehaviorTemplates.periodLabel(StageBehaviorTemplates.PERIOD_DAWN));
        assertEquals("白天", StageBehaviorTemplates.periodLabel(StageBehaviorTemplates.PERIOD_DAY));
        assertEquals("傍晚", StageBehaviorTemplates.periodLabel(StageBehaviorTemplates.PERIOD_DUSK));
        assertEquals("夜里", StageBehaviorTemplates.periodLabel(StageBehaviorTemplates.PERIOD_NIGHT));
        assertEquals("此刻", StageBehaviorTemplates.periodLabel("未知"));
        assertEquals("此刻", StageBehaviorTemplates.periodLabel(null));
    }

    // ==================== 候选池覆盖 ====================

    @Test
    void candidatesCoverAllRestrictedStagesAndPeriods() {
        String[] periods = {StageBehaviorTemplates.PERIOD_DAWN, StageBehaviorTemplates.PERIOD_DAY,
                StageBehaviorTemplates.PERIOD_DUSK, StageBehaviorTemplates.PERIOD_NIGHT};
        for (String stage : StageBehaviorTemplates.restrictedStageCodes()) {
            for (String period : periods) {
                List<StageBehaviorTemplates.BehaviorOption> list =
                        StageBehaviorTemplates.candidatesOf(stage, period);
                assertFalse(list.isEmpty(), stage + "×" + period + " 候选非空");
                for (StageBehaviorTemplates.BehaviorOption o : list) {
                    assertNotNull(o.text(), "候选文本非 null");
                    assertFalse(o.text().isBlank(), stage + "×" + period + " 候选文本非空");
                    assertTrue(isLegalActionType(o.actionType()),
                            stage + " 候选 actionType 合法：" + o.actionType());
                }
            }
        }
    }

    @Test
    void candidatesEmptyForUnrestrictedOrUnknown() {
        assertTrue(StageBehaviorTemplates.candidatesOf("INFANT",
                StageBehaviorTemplates.PERIOD_DAY).isEmpty(), "INFANT 无候选（链外状态机）");
        assertTrue(StageBehaviorTemplates.candidatesOf("YOUTH",
                StageBehaviorTemplates.PERIOD_DAY).isEmpty(), "成年无候选（能力全开放）");
        assertTrue(StageBehaviorTemplates.candidatesOf(null, StageBehaviorTemplates.PERIOD_DAY).isEmpty(),
                "null 阶段空清单");
        assertTrue(StageBehaviorTemplates.candidatesOf("CHILD", null).isEmpty(),
                "null 时段空清单");
        assertTrue(StageBehaviorTemplates.candidatesOf("CHILD", "unknown").isEmpty(),
                "未知时段空清单");
    }

    // ==================== 随机选取 ====================

    @Test
    void pickReturnsCandidateWithStageReason() {
        Random rng = new Random(42L);
        StageBehaviorTemplates.BehaviorOption o =
                StageBehaviorTemplates.pick("CHILD", "学龄期", 14, rng);
        assertNotNull(o, "CHILD×昼 有候选");
        assertFalse(o.text().isBlank());
        assertTrue(o.reason().contains("发育阶段行为"), "reason 标注来源：" + o.reason());
        assertTrue(o.reason().contains("学龄期"), "reason 含阶段中文名");
        assertTrue(o.reason().contains("白天"), "reason 含时段中文名");
    }

    @Test
    void pickFallsBackToCodeWhenLabelMissing() {
        StageBehaviorTemplates.BehaviorOption o =
                StageBehaviorTemplates.pick("ELDER", null, 10, new Random(3L));
        assertNotNull(o);
        assertTrue(o.reason().contains("ELDER"), "缺 label → 用阶段码兜底：" + o.reason());
    }

    @Test
    void pickDeterministicWithSameSeed() {
        Random r1 = new Random(7L);
        Random r2 = new Random(7L);
        StageBehaviorTemplates.BehaviorOption a = StageBehaviorTemplates.pick("ELDER", "老年期", 10, r1);
        StageBehaviorTemplates.BehaviorOption b = StageBehaviorTemplates.pick("ELDER", "老年期", 10, r2);
        assertNotNull(a);
        assertNotNull(b);
        assertEquals(a.text(), b.text(), "同 seed 同结果（确定性）");
    }

    @Test
    void pickNullForUnrestrictedStage() {
        assertNull(StageBehaviorTemplates.pick("PRIME", "壮年期", 12, new Random()),
                "成年阶段无候选 → null（链继续）");
        assertNull(StageBehaviorTemplates.pick("INFANT", "婴儿期", 12, new Random()),
                "INFANT 无候选 → null（链外状态机）");
    }

    @Test
    void pickToleratesNullRng() {
        StageBehaviorTemplates.BehaviorOption o =
                StageBehaviorTemplates.pick("TODDLER", "幼儿期", 8, null);
        assertNotNull(o, "null 随机源内部兜底新建");
    }

    /** actionType 合法键（对齐普通 NPC 链既有键集：""=杂务/其他、play/rest/chat）。 */
    private static boolean isLegalActionType(String actionType) {
        return actionType == null || actionType.isEmpty() || "play".equals(actionType)
                || "rest".equals(actionType) || "chat".equals(actionType);
    }

    // ==================== D26：避开一组近期说过的骨架 ====================

    /**
     * 近期说过的全部被排除：无论随机源怎样，都不可能再落到这几句上。
     *
     * <p>为什么要把池子里除一句之外全排除：这正是「环形复读」的现场——只要排除集比池子小，
     * 随机迟早转回来；把排除集做到池子差一，结果就必须是剩下的那一句。</p>
     */
    @Test
    void pickAvoidsAllRecentTexts() {
        List<StageBehaviorTemplates.BehaviorOption> pool =
                StageBehaviorTemplates.candidatesOf("ANCIENT", StageBehaviorTemplates.PERIOD_DAY);
        assertTrue(pool.size() >= 3, "白日老年期候选应至少 3 条，实际 " + pool.size());
        StageBehaviorTemplates.BehaviorOption last = pool.get(pool.size() - 1);
        List<String> avoid = new java.util.ArrayList<>();
        for (int i = 0; i < pool.size() - 1; i++) {
            avoid.add(pool.get(i).text());
        }
        for (long seed = 0; seed < 5; seed++) {
            StageBehaviorTemplates.BehaviorOption picked = StageBehaviorTemplates.pick(
                    "ANCIENT", "耄耋", 12, new Random(seed), avoid);
            assertNotNull(picked);
            assertEquals(last.text(), picked.text(),
                    "整池里只剩一条没说过，必须落到它（seed=" + seed + "）");
        }
    }

    /**
     * 整池都被说过时降级：先退到「只避开最近一条」；池子只剩一条时照常返回——
     * 决策链绝不能因为「话都说过了」而空转。
     */
    @Test
    void pickDegradesInsteadOfReturningNull() {
        List<StageBehaviorTemplates.BehaviorOption> pool =
                StageBehaviorTemplates.candidatesOf("TODDLER", StageBehaviorTemplates.PERIOD_NIGHT);
        List<String> all = new java.util.ArrayList<>();
        for (StageBehaviorTemplates.BehaviorOption o : pool) {
            all.add(o.text());
        }
        StageBehaviorTemplates.BehaviorOption picked = StageBehaviorTemplates.pick(
                "TODDLER", "幼儿期", 23, new Random(3L), all);
        assertNotNull(picked, "整池都说过了也不能返回 null");
        assertNotEquals(all.get(0), picked.text(),
                "降级的第一档：至少避开最近一条（首项=最近）");
    }

    /** 空/空白排除集与旧单参调用的行为完全一致（向后兼容）。 */
    @Test
    void pickWithEmptyAvoidEqualsLegacyCall() {
        Random a = new Random(11L);
        Random b = new Random(11L);
        assertEquals(StageBehaviorTemplates.pick("ELDER", "老年期", 10, a).text(),
                StageBehaviorTemplates.pick("ELDER", "老年期", 10, b, List.of()).text(),
                "空排除集不应改变随机结果");
    }
}
