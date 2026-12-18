package com.holzyn.actor.domain.worldgen.service;

import com.holzyn.actor.shared.view.WorldMode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * WorldGenRenderer（6 维 JSON → world_foundation.md 渲染，移植 render_worldview.py 语义）单元测试。
 * <p>职责：验证——prose 段落 / table 表格 / list 列表渲染、essence 引用定调句、空字段跳过、
 * 维度包裹解析、缺维度文件跳过、输出 meta/world_foundation.md。</p>
 */
class WorldGenRendererTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private LocalArchiveService archiveService;
    private WorldGenRenderer renderer;
    private Path dataDir;

    @BeforeEach
    void setUp() throws IOException {
        dataDir = Files.createTempDirectory("worldgen-render-test");
        archiveService = new LocalArchiveService();
        ReflectionTestUtils.setField(archiveService, "dataDir", dataDir.toString());
        renderer = new WorldGenRenderer(archiveService);
    }

    @AfterEach
    void tearDown() throws IOException {
        if (dataDir != null && Files.exists(dataDir)) {
            try (var walk = Files.walk(dataDir)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                        // 忽略
                    }
                });
            }
        }
    }

    /** 解析 JSON 为节点（测试用）。 */
    private static JsonNode parse(String json) {
        try {
            return MAPPER.readTree(json);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void renderSingleDimensionProducesMarkdown() {
        String json = """
                {
                  "core_laws": {
                    "essence": "灵气循雾脉流转，离脉则力竭",
                    "power_system": "四阶修炼体系。",
                    "axioms": [
                      {"name": "雾脉守恒", "statement": "灵气总量守恒", "cost": "施法耗灵", "boundary": "禁区无效", "enforcement": "雾脉自行纠正"}
                    ],
                    "taboos": ["弑杀雾脉之灵"],
                    "power_manifestation": "雾光环绕"
                  }
                }
                """;
        String md = renderer.renderDimension(parse(json), "core_laws");
        assertTrue(md.contains("## 一、核心法则"));
        assertTrue(md.contains("> 灵气循雾脉流转，离脉则力竭"), "essence 应为引用定调句");
        assertTrue(md.contains("### 力量体系"));
        assertTrue(md.contains("| 名称 | 陈述 | 代价 | 边界 | 执行 |"), "表格应有表头");
        assertTrue(md.contains("| 雾脉守恒 | 灵气总量守恒 |"));
        assertTrue(md.contains("- 弑杀雾脉之灵"), "list 应为无序列表");
    }

    @Test
    void emptyFieldsSkipped() {
        String json = """
                {
                  "existence": {
                    "essence": "万物有寿",
                    "calendar": "一年十二月",
                    "lifespan": "",
                    "death": "魂魄归雾",
                    "disease_and_birth": "医馆行针"
                  }
                }
                """;
        String md = renderer.renderDimension(parse(json), "existence");
        assertTrue(md.contains("### 历法"));
        assertTrue(!md.contains("### 寿命与衰老"), "空字段应跳过");
    }

    @Test
    void renderAllWritesWorldFoundationMd() throws IOException {
        Path ws = archiveService.taskWorkspace(5L, 7L);
        // 只写 2 个维度文件（缺其余维度 → 跳过）
        archiveService.writeJson(ws, "world/core_laws.json",
                "{\"core_laws\":{\"essence\":\"法则定调\",\"power_system\":\"四阶\",\"axioms\":[],\"taboos\":[],\"power_manifestation\":\"雾光\"}}");
        archiveService.writeJson(ws, "world/information.json",
                "{\"information\":{\"essence\":\"信息定调\",\"info_speed\":\"三日\",\"knowledge_medium\":\"玉简\",\"info_barriers\":\"垄断\",\"rumor_and_truth\":\"失真\"}}");

        WorldGenRenderer.RenderResult result = renderer.render(ws, "测试世界观");
        assertEquals(2, result.sections());
        assertEquals("meta/world_foundation.md", result.outputPath());
        Path out = ws.resolve("meta/world_foundation.md");
        assertTrue(Files.exists(out));
        String content = Files.readString(out);
        assertTrue(content.startsWith("# 测试世界观"));
        assertTrue(content.contains("## 一、核心法则"));
        assertTrue(content.contains("## 六、信息传播"));
        assertTrue(content.contains("---"));
    }

    @Test
    void dailyDimensionRendersUnderItsOwnTitle() {
        String json = """
                {
                  "daily_life": {
                    "essence": "一户人家、半条街、两门手艺",
                    "household": "三代同住，长兄管账。",
                    "neighbors": "前街卖豆腐，后巷打铁。",
                    "trades": "镇上多半靠水吃饭。",
                    "crafts": [
                      {"name": "竹编", "who": "李家阿婆", "where": "巷口", "when": "晴天的下午"}
                    ],
                    "daily_route": "井台—市集—河边",
                    "manners": "进门先问吃过了没。"
                  }
                }
                """;
        String md = renderer.renderDimension(parse(json), "daily_life", WorldMode.DAILY);
        assertTrue(md.contains("## 三、人际与营生"), "日常版第三维是人际与营生");
        assertTrue(md.contains("### 家庭结构"));
        assertTrue(md.contains("| 名称 | 谁在做 | 在哪 | 什么时候 |"));
        assertFalse(md.contains("社会权力"), "日常版不能出现社会权力标题");
        // 同一份产物按正常版渲染时不认识 daily_life，退化成键名标题（保证不是崩溃而是可见的降级）
        String fallback = renderer.renderDimension(parse(json), "daily_life", WorldMode.NORMAL);
        assertTrue(fallback.startsWith("## daily life"));
    }

    @Test
    void renderDailyModeReadsDailyWorkflowDimensions() throws IOException {
        Path ws = archiveService.taskWorkspace(5L, 8L);
        archiveService.writeJson(ws, "world/core_laws.json",
                "{\"core_laws\":{\"essence\":\"日子有日子的规矩\",\"common_sense\":\"水要挑、柴要劈\","
                        + "\"rules\":[],\"taboos\":[],\"rhythm\":\"天亮即起\"}}");
        archiveService.writeJson(ws, "world/daily_life.json",
                "{\"daily_life\":{\"essence\":\"一亩三分地\",\"household\":\"三口之家\"}}");
        // 正常版才有的 society：日常版渲染时既不会读它，也不该出现在输出里
        archiveService.writeJson(ws, "world/society.json",
                "{\"society\":{\"essence\":\"宗门林立\",\"forces\":[{\"name\":\"青云宗\"}]}}");

        WorldGenRenderer.RenderResult result = renderer.render(ws, "小镇日常", WorldMode.DAILY);
        assertEquals(2, result.sections(), "只渲染日常版维度档里的两个文件");
        String md = result.markdown();
        assertTrue(md.contains("## 三、人际与营生"));
        assertTrue(md.contains("### 生活常识"), "日常版核心法则的小节换成生活向字段");
        assertFalse(md.contains("青云宗"), "日常版不读 society 文件");
        assertFalse(md.contains("力量体系"));
    }
}
