package com.holzyn.actor.domain.growth.persona;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests of PersonaRenderer, the sharded profile renderer of O6 track G1a.
 *
 * Taking the baseline fixture, the full 11-dimension view of Shen Yanqiu, as input, they verify three things. First, the
 * completeness of the 11 dimensions: a full render produces 11 sections carrying the expected titles. Second, the length
 * matching the measured O6 baseline: a full render is about 3120 characters or 1930 tokens, calibrated at 0.62 by
 * measurement, while the shard used for decisions is about 650 tokens, roughly 80 percent below the current character
 * card of 3263 tokens. Third, determinism: the same input renders byte for byte identically, which keeps the prompt
 * prefix stable and the cache hits coming.
 *
 * Owning module: domain/growth/persona, on the test side.
 */
class PersonaRendererTest {

    /** Class-path location of the baseline fixture. */
    private static final String FIXTURE = "growth/persona_sample_shenyanqiu.json";

    /** The renderer, which is stateless and can be constructed directly. */
    private final PersonaRenderer renderer = new PersonaRenderer();

    /** Reads the baseline fixture. */
    private PersonaProfile fixture() throws IOException {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(FIXTURE)) {
            assertNotNull(in, "基准夹具缺失：" + FIXTURE);
            return PersonaJson.read(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        }
    }

    /** The module projection context matching the baseline fixture, whose structural columns, stage, lineage, knowledge and goals come from the existing modules. */
    private PersonaRenderContext fixtureContext() {
        PersonaRenderContext c = new PersonaRenderContext();
        c.setName("沈砚秋");
        c.setGender("男");
        c.setRace("人族");
        c.setSubRace("汉");
        c.setTitle("青禾村村长 · 沈氏宗族族长");
        c.setAffiliation("沈氏宗族 / 青禾村公所");
        c.setOccupation("村长（兼宗族族长、里正）");
        c.setLocation("沈氏祠堂");
        c.setCurrentActivity("在祠堂与族老议事");
        c.setAgeYears(62);
        c.setBirthLabel("青禾历前 62 年 3 月 11 日");
        c.setStageLabel("老年期（ELDER）");
        c.setStageEnteredLabel("青禾历 53 年 1 月（60 岁）");
        c.setCapacityRatio(0.61);
        c.setPeakAge(30d);
        c.setDeathRiskAnnual(0.02);
        return c;
    }

    /**
     * A full render produces 11 sections with the correct first and last titles.
     */
    @Test
    void renderFullHasElevenBlocks() throws IOException {
        PersonaProfile p = fixture();
        String text = renderer.renderFull(p, fixtureContext());
        PersonaRenderer.Measure m = PersonaRenderer.measure(text);
        assertEquals(11, m.blocks(), "全量渲染应产出 11 个段（11 维）");
        assertTrue(text.contains("【身份与社会】"), "应含 ① 标题");
        assertTrue(text.contains("【社会面具】"), "应含 ⑪ 标题");
        assertTrue(text.contains("【发育·遗传·谱系】"), "应含 ⑩ 标题");
        assertTrue(text.contains("沈砚秋"), "应含姓名（结构列投影）");
        assertTrue(text.contains("青禾方言"), "应含语言指纹内容");
        assertTrue(text.contains("触发物"), "应含创伤触发物");
    }

    /**
     * The length of a full render matches the measured O6 baseline of 3120 characters or 1930 tokens, with a 25 percent
     * engineering margin either way.
     */
    @Test
    void renderFullMatchesOctBaseline() throws IOException {
        String text = renderer.renderFull(fixture(), fixtureContext());
        int chars = text.length();
        int measured = PersonaRenderer.measuredTokens(text);
        assertTrue(chars >= 2600 && chars <= 4000,
                "全量渲染字符数应贴近 O6 基线 3120（±25% 工程冗余），实际 " + chars);
        assertTrue(measured >= 1400 && measured <= 2500,
                "按 0.62 token/字符 对照 O6 基线 ≈1930，实际 " + measured);
    }

    /**
     * Render determinism: the same input renders byte for byte identically twice, which is the premise of a stable prompt
     * prefix and of cache hits.
     */
    @Test
    void renderIsDeterministic() throws IOException {
        PersonaProfile p = fixture();
        PersonaRenderContext c = fixtureContext();
        assertEquals(renderer.renderFull(p, c), renderer.renderFull(p, c), "同一输入必须逐字节一致");
        assertEquals(renderer.renderShardsForScene(p, c, "action_gen"),
                renderer.renderShardsForScene(p, c, "action_gen"), "分片渲染同样必须确定");
    }

    /**
 * The decision-scene shard injects everything, following the decision of not to set a hard character budget
     * per shard so that the information reaches the AI request complete.
     */
    @Test
    void renderDecisionShardsFullInjection() throws IOException {
        String text = renderer.renderShardsForScene(fixture(), fixtureContext(), "action_gen");
        // The shard combination S1 S2 S4 S6 S8 makes exactly five sections
        assertEquals(5, PersonaRenderer.measure(text).blocks(), "决策场景应注入 5 个分片");
        assertTrue(text.contains("【Identity anchor】") && text.contains("【Traits and values】")
                        && text.contains("【Body & physiology】") && text.contains("【Habits & routine】")
                        && text.contains("【Social mask】"),
                "决策场景分片组合应为 S1 S2 S4 S6 S8");
        assertFalse(text.contains("【Voice print】"), "决策场景不应注入 S3（语言指纹）");
        // No budget applies, so the core constitution row of S4 stays complete with strength, stamina, agility and
        // balance instead of being cut by a shard budget into a fragment such as a lone strength value
        assertTrue(text.contains("力量") && text.contains("耐力") && text.contains("敏捷") && text.contains("平衡"),
                "S4 体质核心行应完整（此前被分片字符预算截断）");
    }

    /**
     * The SALL switch expands to S1 to S11, while an unknown shard code is ignored without raising an error.
     */
    @Test
    void renderShardsSallExpands() throws IOException {
        PersonaProfile p = fixture();
        PersonaRenderContext c = fixtureContext();
        String sall = renderer.renderShards(p, c, List.of(PersonaSchema.Shards.SALL));
        assertEquals(11, PersonaRenderer.measure(sall).blocks(), "SALL 应展开为 11 个分片");
        String unknown = renderer.renderShards(p, c, List.of("S99"));
        assertEquals("", unknown, "未知分片码应被忽略（不抛异常、不产出内容）");
    }

    /**
     * A subset of dimensions renders per-dimension, as the main front end needs for its read-only blocks and the debug
     * page for a dimension-by-dimension comparison.
     */
    @Test
    void renderDimsSubset() throws IOException {
        String text = renderer.renderDims(fixture(), fixtureContext(),
                List.of(PersonaSchema.Dims.MASK, PersonaSchema.Dims.VOICE));
        assertEquals(2, PersonaRenderer.measure(text).blocks(), "按维渲染应只产出请求的两维");
        assertTrue(text.contains("【社会面具】") && text.contains("【语言与表达】"));
        assertFalse(text.contains("【身份与社会】"), "未请求的维不应出现");
    }

    /**
     * The mask shard injects only the situations relevant to the moment, so a given context no longer lists all eight
     * situations.
     */
    @Test
    void maskShardUsesCurrentContexts() throws IOException {
        PersonaProfile p = fixture();
        PersonaRenderContext c = fixtureContext();
        c.setMaskContexts(List.of("before_rival", "public_place"));
        String s8 = renderer.renderShards(p, c, List.of(PersonaSchema.Shards.S8));
        assertTrue(s8.contains("对仇怨对象"), "应注入当前情境（对仇怨对象）");
        assertTrue(s8.contains("公共场合"), "应注入当前情境（公共场合）");
        assertFalse(s8.contains("对伴侣"), "未命中的情境不应注入");
        assertTrue(s8.contains("面具破绽"), "破绽（失态触发物）必须始终保留");
    }

    /**
     * An empty profile with an empty context throws nothing and yields an empty string, blocking nothing.
     */
    @Test
    void renderNullProfileIsBlank() {
        assertEquals("", renderer.renderFull(null, null));
        assertEquals("", renderer.renderShards(null, null, List.of(PersonaSchema.Shards.S1)));
        assertEquals("", renderer.renderFull(PersonaProfile.empty(1L, 1L), null),
                "空档案（无任何维）应产出空串");
    }

    /**
     * Resident dialog scene (crowd_dialog_system) must carry the voice fingerprint: the scene registration is the switch
     * for whether a resident has an accent at all. Before it, residents rendered structure columns only and none of the
     * twelve voice fields reached a prompt. The shard set has to keep S3, and the rendered text has to show the voice
     * header with its sentence-length and catchphrase lines.
     */
    @Test
    void crowdDialogSceneIncludesVoiceFingerprint() throws IOException {
        List<String> shards = PersonaSchema.shardsForScene("crowd_dialog_system");
        assertTrue(shards.contains(PersonaSchema.Shards.S3), "居民对话场景必须含 S3 语言指纹: " + shards);
        assertTrue(shards.contains(PersonaSchema.Shards.S1), "居民也要身份锚定");
        assertFalse(shards.contains(PersonaSchema.Shards.S10), "居民没有外貌维，不必多注入 S10");

        String text = renderer.renderShardsForScene(fixture(), fixtureContext(), "crowd_dialog_system");
        assertTrue(text.contains("【Voice print】"), "渲染产物应含【Voice print】段头");
        assertTrue(text.contains("句长"), "应含句长行");
        assertTrue(text.contains("口头禅"), "应含口头禅行");
    }

    /**
     * Writes a sample of the rendered output to target/growth/ for manual review, since the official baseline sample is
     * copied from this test output into src/test/resources for archival.
     */
    @Test
    void dumpRenderSample() throws IOException {
        PersonaProfile p = fixture();
        PersonaRenderContext c = fixtureContext();
        String full = renderer.renderFull(p, c);
        String action = renderer.renderShardsForScene(p, c, "action_gen");
        String dialog = renderer.renderShardsForScene(p, c, "dialog_system");
        StringBuilder sb = new StringBuilder();
        sb.append("=== 全量 11 维（renderFull）===\n").append(full).append("\n\n");
        sb.append("=== 决策场景分片 action_gen（S1 S2 S4 S6 S8）===\n").append(action).append("\n\n");
        sb.append("=== 单聊场景分片 dialog_system（S1 S2 S3 S7 S8 S10）===\n").append(dialog).append("\n\n");
        sb.append("=== 量测 ===\n");
        sb.append("全量：").append(PersonaRenderer.measure(full)).append('\n');
        sb.append("决策：").append(PersonaRenderer.measure(action)).append('\n');
        sb.append("单聊：").append(PersonaRenderer.measure(dialog)).append('\n');
        Path out = Path.of("target", "growth", "persona_render_sample_shenyanqiu.txt");
        Files.createDirectories(out.getParent());
        Files.writeString(out, sb.toString(), StandardCharsets.UTF_8);
        assertTrue(Files.exists(out), "渲染样本应写入 " + out.toAbsolutePath());
    }

    /**
     * The ability self-assessment card of P1 item 1.2 in the S5 ability and knowledge shard: with an assessment the self
     * line appears, giving the score per domain plus one overall sentence, and without one the line is omitted for
     * compatibility with older data.
     */
    @Test
    void abilityShardRendersSelfEfficacy() throws IOException {
        PersonaProfile p = fixture();
        PersonaDims.Ability ab = p.getDims().getAbility() == null ? new PersonaDims.Ability() : p.getDims().getAbility();
        ab.getSelfEfficacy().put("农事耕作", 4);
        ab.getSelfEfficacy().put("记账算筹", 2);
        ab.setSelfComment("农活是把好手，就是算账总犯迷糊");
        p.getDims().setAbility(ab);

        String s5 = renderer.renderShards(p, fixtureContext(), List.of(PersonaSchema.Shards.S5));
        assertTrue(s5.contains("自评"), "S5 应含自评行");
        assertTrue(s5.contains("农事耕作=4/5"), "自评领域+分数");
        assertTrue(s5.contains("记账算筹=2/5"), "自评领域+分数（低分领域）");
        assertTrue(s5.contains("整体：农活是把好手，就是算账总犯迷糊"), "整体自评一句");
    }

    /**
     * Compatibility of the ability self-assessment card: an older profile without an assessment emits no self line, so
     * there is no noise.
     */
    @Test
    void abilityShardSkipsEmptySelfEfficacy() throws IOException {
        PersonaProfile p = fixture();
        if (p.getDims().getAbility() != null) {
            p.getDims().getAbility().getSelfEfficacy().clear();
            p.getDims().getAbility().setSelfComment(null);
        }
        String s5 = renderer.renderShards(p, fixtureContext(), List.of(PersonaSchema.Shards.S5));
        assertFalse(s5.contains("自评"), "无自评不应输出自评行：" + s5);
    }
}