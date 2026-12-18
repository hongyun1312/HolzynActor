package com.holzyn.actor.domain.settings.service;

import com.holzyn.actor.shared.util.PromptSegments;
import com.holzyn.actor.shared.port.agent.AgentContextPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * PromptService 单测（domain/settings/service，同包——随被测类从 domain/character/service 迁来）。
 * <p>职责：锁定「本场背景」占位符契约（社会对话层说话意愿修复 A 层）——
 * 群聊编排 Prompt 必须把触发本次交谈的缘由（世界事件文本 / 日常闲聊说明）传给模板，
 * 缺失时给兜底文案（不得留空占位符）。</p>
 */
class PromptServiceTest {

    private PromptCatalog templateService;
    private AgentContextPort contextPort;
    private PromptService service;

    @BeforeEach
    void setUp() {
        templateService = Mockito.mock(PromptCatalog.class);
        service = new PromptService(new ObjectMapper(), templateService);
        when(templateService.render(anyLong(), any(), anyString(), any())).thenReturn("rendered");
        //：段装配去重改走 AgentContextPort（agent 的实现），测试里直接接到真实实现，
        // 这样「去重」这条断言仍验的是线上那份逻辑，而不是一个空桩
        contextPort = Mockito.mock(AgentContextPort.class);
        when(contextPort.dedupeSegments(anyString()))
                .thenAnswer(inv -> PromptSegments.dedupe(inv.getArgument(0, String.class)));
        // 世界段前缀/简报与占位符无关：空串即「不加前缀」，保持既有断言口径
        when(contextPort.worldContextPrefix(any(), any())).thenReturn("");
        when(contextPort.worldBrief(any())).thenReturn("");
        ReflectionTestUtils.setField(service, "aiContextInjector", contextPort);
    }

    /** 背景传入 → 占位符 background = 原文（开场轮「有话可议」的事实源）。 */
    @Test
    void groupOrchestratorPromptPassesBackground() {
        service.buildGroupOrchestratorPrompt(1L, 1L, "成员摘要", "最近消息", "世界事件后的自发回应——村口老槐树被雷劈了");

        Map<String, Object> ph = capturePlaceholders();
        assertEquals("世界事件后的自发回应——村口老槐树被雷劈了", ph.get("background"));
        assertEquals("成员摘要", ph.get("members_summary"));
        assertEquals("最近消息", ph.get("context"));
    }

    /** 背景为空 → 兜底文案（明确告知「本场为日常自发交谈，无特定缘由」，不留空段）。 */
    @Test
    void groupOrchestratorPromptFallsBackWhenBackgroundBlank() {
        service.buildGroupOrchestratorPrompt(1L, 1L, "成员摘要", "", "   ");

        Map<String, Object> ph = capturePlaceholders();
        assertTrue(String.valueOf(ph.get("background")).contains("日常自发交谈"),
                "空背景必须给兜底文案");
    }

    /** 4 参重载（无背景调用方）委托 5 参重载，同样给兜底文案（占位符契约不破裂）。 */
    @Test
    void groupOrchestratorPromptFourArgDelegates() {
        service.buildGroupOrchestratorPrompt(1L, 1L, "成员摘要", "最近消息");

        Map<String, Object> ph = capturePlaceholders();
        assertTrue(ph.containsKey("background"), "4 参重载也必须填充 background 占位符");
        assertTrue(String.valueOf(ph.get("background")).contains("日常自发交谈"));
    }

    /**
     * 占位符捕获视图（契约参数是 {@code PromptVars}，测试仍按「键 → 值」断言，
     * 免得每条断言都写一遍 items() 遍历）。
     */
    private static Map<String, Object> asMap(com.holzyn.actor.shared.dto.platform.PromptVars vars) {
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        if (vars != null && vars.items() != null) {
            for (com.holzyn.actor.shared.dto.platform.PromptVar v : vars.items()) {
                if (v != null) {
                    out.put(v.key(), v.value());
                }
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> capturePlaceholders() {
        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_GROUP), cap.capture());
        return asMap(cap.getValue());
    }

    // ==================== 主动记忆检索注入（P1 ②-1） ====================

    /** action_gen 6 参重载：主动段传入 → {{proactive_memory}} 占位符 = 段原文。 */
    @Test
    void actionGenPromptPassesProactiveMemory() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "【主动想起】此刻你主动想起…");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        Map<String, Object> ph = asMap(cap.getValue());
        assertEquals("【主动想起】此刻你主动想起…", ph.get("proactive_memory"));
        assertEquals("人设", ph.get("persona_summary"));
        assertEquals("情境", ph.get("situation"));
    }

    /** action_gen 5 参重载委托 6 参：proactive_memory 空占位（不注入，行为不变）。 */
    @Test
    void actionGenPromptFiveArgDelegatesWithEmptyProactive() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        Map<String, Object> ph = asMap(cap.getValue());
        assertEquals("", ph.get("proactive_memory"), "5 参重载 proactive_memory 空占位");
    }

    /** action_gen 6 参：主动段空白 → 空占位（模板零噪音）。 */
    @Test
    void actionGenPromptBlankProactiveIsEmpty() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "   ");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        assertEquals("", asMap(cap.getValue()).get("proactive_memory"), "空白段 → 空占位");
    }

    // ==================== MUSE 策略切换注入（P1 ①-3） ====================

    /** action_gen 7 参重载：策略偏好段传入 → {{strategy_preference}} 占位符 = 段原文。 */
    @Test
    void actionGenPromptPassesStrategyPreference() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "【主动想起】…",
                "【策略偏好】面对「农事耕作」这类事你自认把握不大，更倾向谨慎行事");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        Map<String, Object> ph = asMap(cap.getValue());
        assertEquals("【策略偏好】面对「农事耕作」这类事你自认把握不大，更倾向谨慎行事",
                ph.get("strategy_preference"));
        assertEquals("【主动想起】…", ph.get("proactive_memory"), "7 参重载同时传递主动段");
    }

    /** action_gen 6 参重载委托 7 参：strategy_preference 空占位（不注入，行为不变）。 */
    @Test
    void actionGenPromptSixArgDelegatesWithEmptyStrategyPreference() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "【主动想起】…");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        Map<String, Object> ph = asMap(cap.getValue());
        assertEquals("", ph.get("strategy_preference"), "6 参重载 strategy_preference 空占位");
        assertEquals("【主动想起】…", ph.get("proactive_memory"));
    }

    /** action_gen 7 参：策略偏好段空白 → 空占位（模板零噪音）。 */
    @Test
    void actionGenPromptBlankStrategyPreferenceIsEmpty() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "", "   ");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        assertEquals("", asMap(cap.getValue()).get("strategy_preference"), "空白段 → 空占位");
    }

    // ==================== 潜在世界预测注入（P1 ③-2） ====================

    /** action_gen 8 参重载：世界走向段传入 → {{world_outlook}} 占位符 = 段原文。 */
    @Test
    void actionGenPromptPassesWorldOutlook() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "【主动想起】…",
                "【策略偏好】谨慎行事", "【未来一天世界走向】明日粮价恐再涨");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        Map<String, Object> ph = asMap(cap.getValue());
        assertEquals("【未来一天世界走向】明日粮价恐再涨", ph.get("world_outlook"));
        assertEquals("【主动想起】…", ph.get("proactive_memory"), "8 参重载同时传递主动段");
        assertEquals("【策略偏好】谨慎行事", ph.get("strategy_preference"), "8 参重载同时传递策略段");
    }

    /** action_gen 7 参重载委托 8 参：world_outlook 空占位（不注入，行为不变）。 */
    @Test
    void actionGenPromptSevenArgDelegatesWithEmptyWorldOutlook() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "【主动想起】…",
                "【策略偏好】谨慎行事");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        Map<String, Object> ph = asMap(cap.getValue());
        assertEquals("", ph.get("world_outlook"), "7 参重载 world_outlook 空占位");
        assertEquals("【主动想起】…", ph.get("proactive_memory"));
        assertEquals("【策略偏好】谨慎行事", ph.get("strategy_preference"));
    }

    /** action_gen 8 参：世界走向段空白 → 空占位（模板零噪音）。 */
    @Test
    void actionGenPromptBlankWorldOutlookIsEmpty() {
        service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "", "", "   ");

        ArgumentCaptor<com.holzyn.actor.shared.dto.platform.PromptVars> cap =
                ArgumentCaptor.forClass(com.holzyn.actor.shared.dto.platform.PromptVars.class);
        verify(templateService).render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), cap.capture());
        assertEquals("", asMap(cap.getValue()).get("world_outlook"), "空白段 → 空占位");
    }

    // ==================== 批 6 收口：段位骨架前缀 ====================

    /** action_gen 前置 段1A【World setting】稳定简报（决策骨架 段1A+1C+2D+2E 补齐）。 */
    @Test
    void actionGenPromptPrependsWorldviewBrief() {
        //：npc/角色侧只认 AgentContextPort——不再换掉 setUp 的那个 mock，只补本用例的桩，
        // 否则 dedupeSegments（段装配去重）会跟着变 null，整段 prompt 直接变 null
        when(contextPort.worldBrief(1L)).thenReturn("青禾村四面环山，村西有溪，沈氏宗族掌村。");

        String prompt = service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom");
        assertTrue(prompt.startsWith("【World setting】\n青禾村四面环山"),
                "action_gen 必须前置 段1A【World setting】稳定简报");
        assertTrue(prompt.contains("rendered"), "模板正文须保留在段 1A 之后");
    }

    /** action_gen 注入器未装配 → 原样渲染（fail-open 零阻断）。 */
    @Test
    void actionGenPromptNoPrefixWhenInjectorMissing() {
        String prompt = service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom");
        assertEquals("rendered", prompt, "注入器未装配时不得注入前缀");
    }

    /** world_event 前置 段1A【World setting】+ 段2D【World now】（世界视角）。 */
    @Test
    void worldEventPromptPrependsWorldDynamics() {
        when(contextPort.worldContextPrefix(1L, null))
                .thenReturn("【World setting】青禾村\n\n【World now】\n世界历 0420年05月15日 06时00分 · 夏 · 天气晴");

        String prompt = service.buildWorldEventPrompt(1L, 1L, "世界观", "情境");
        assertTrue(prompt.startsWith("【World setting】"), "world_event 必须前置 段1A 世界观");
        assertTrue(prompt.contains("【World now】"), "world_event 应含段2D 世界动态");
        assertTrue(prompt.contains("rendered"));
    }

    /** group_orchestrator 前置 段1A【World setting】+ 段2D【World now】（世界视角统一收口）。 */
    @Test
    void groupOrchestratorPromptPrependsWorldDynamics() {
        when(contextPort.worldContextPrefix(1L, null))
                .thenReturn("【World setting】青禾村\n\n【World now】\n世界历 0420年05月15日 06时00分 · 夏 · 天气晴");

        String prompt = service.buildGroupOrchestratorPrompt(1L, 1L, "成员摘要", "最近消息");
        assertTrue(prompt.startsWith("【World setting】"), "group_orchestrator 必须前置 段1A 世界观");
        assertTrue(prompt.contains("【World now】"), "group_orchestrator 应含段2D 世界动态");
        assertTrue(prompt.contains("rendered"));
    }

    /** world_event / group_orchestrator 注入器未装配 → 原样渲染（fail-open 零阻断）。 */
    @Test
    void worldViewPromptsNoPrefixWhenInjectorMissing() {
        assertEquals("rendered", service.buildWorldEventPrompt(1L, 1L, "世界观", "情境"));
        assertEquals("rendered", service.buildGroupOrchestratorPrompt(1L, 1L, "成员摘要", "最近消息"));
    }

    // ==================== P1-6 段装配去重 ====================

    /**
     * action_gen 出口按段头去重：人设段与感知段各注一次【当前环境】、事实段与感知段各带一行
     * [世界状态版本] 时，最终 prompt 只允许各出现一次（实跑 18/1215 命中双份）。
     */
    @Test
    void actionGenPromptDedupesRepeatedSegments() {
        when(templateService.render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), any()))
                .thenReturn("【人设】老王\n\n"
                        + "【当前环境】冬日傍晚，天已经全黑了（体感 −3℃）\n\n"
                        + "【当前环境】冬日傍晚，天已经全黑了（体感 −3℃）\n\n"
                        + "[世界状态版本 gs62287774161/v7]\n\n"
                        + "[世界状态版本 gs62287774161/v7]\n\n"
                        + "【要求】按人设行动");

        String prompt = service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom", "记忆", "策略", "走向");

        assertEquals(1, countOccurrences(prompt, "【当前环境】"), "环境段只允许一份：" + prompt);
        assertEquals(1, countOccurrences(prompt, "[世界状态版本"), "版本行只允许一份：" + prompt);
        assertTrue(prompt.contains("【要求】按人设行动"), "后续段必须保留：" + prompt);
    }

    /** 无重复时 prompt 不被改动（去重不得误伤正常行文）。 */
    @Test
    void actionGenPromptUnchangedWhenNoDuplicates() {
        String rendered = "【当前环境】晴\n【要求】按人设行动";
        when(templateService.render(anyLong(), any(), eq(PromptCatalog.CODE_ACTION), any()))
                .thenReturn(rendered);
        assertEquals(rendered, service.buildActionGenPrompt(1L, 1L, "人设", "情境", "tom"));
    }

    private static int countOccurrences(String text, String needle) {
        int n = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            n++;
            idx += needle.length();
        }
        return n;
    }
}