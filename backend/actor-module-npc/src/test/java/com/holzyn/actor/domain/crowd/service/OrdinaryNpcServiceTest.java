package com.holzyn.actor.domain.crowd.service;

import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.crowd.vo.FieldDictPreviewVO;
import com.holzyn.actor.domain.crowd.vo.FieldDictVO;
import com.holzyn.actor.domain.crowd.vo.OrdinaryNpcDraftVO;
import com.holzyn.actor.shared.dto.worldgen.RelationSlotView;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import com.holzyn.actor.domain.crowd.service.OrdinaryNpcService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * OrdinaryNpcService 纯逻辑单元测试（分类体系重构后）。
 * <p>职责：验证多字段筛选匹配（match）/排序（sorter）、标准字段数据拟定解析
 * （parseFieldDict 字段树 + 主次分类字段 + 去重）与清洗（cleanFieldDict）、
 * 字段取值与分组概况（fieldValue/fieldGroupOverview）、AI 居民草稿解析（parseDrafts，含次级种族）、
 * 项目级调度解析（parseProjectSchedule 主分类分组 + 归属指令）。</p>
 */
class OrdinaryNpcServiceTest {

    // ==================== 居民草稿解析（parseDrafts，含次级种族） ====================

    /**
     * 居民草稿解析：顶层数组完整字段透传（含次级种族 subRace 与年龄整数）。
     */
    @Test
    void parseDraftsReadsTopLevelArrayWithSubRace() {
        List<OrdinaryNpcDraftVO> drafts = OrdinaryNpcService.parseDrafts(
                "[{\"name\":\"阿福\",\"gender\":\"男\",\"race\":\"人族\",\"subRace\":\"汉族\",\"age\":28,"
                        + "\"affiliation\":\"临江渔村\",\"location\":\"临江码头\",\"occupation\":\"渔夫\","
                        + "\"detail\":\"世代打渔的渔村青年\"}]");
        assertEquals(1, drafts.size());
        OrdinaryNpcDraftVO d = drafts.get(0);
        assertEquals("阿福", d.name());
        assertEquals("男", d.gender());
        assertEquals("人族", d.race());
        assertEquals("汉族", d.subRace());
        assertEquals(28, d.age());
        assertEquals("临江渔村", d.affiliation());
        assertEquals("临江码头", d.location());
        assertEquals("渔夫", d.occupation());
        assertTrue(d.detail().contains("世代打渔"));
    }

    /**
     * 居民草稿解析：兼容顶层对象含 residents 数组 + snake_case 次级种族字段（sub_race）。
     */
    @Test
    void parseDraftsReadsResidentsFieldAndSnakeCaseSubRace() {
        List<OrdinaryNpcDraftVO> drafts = OrdinaryNpcService.parseDrafts(
                "{\"residents\":[{\"name\":\"翠娘\",\"race\":\"妖精\",\"sub_race\":\"猫妖\"}]}");
        assertEquals(1, drafts.size());
        assertEquals("妖精", drafts.get(0).race());
        assertEquals("猫妖", drafts.get(0).subRace());
    }

    /**
     * 居民草稿解析：Markdown 代码块包裹 + 首尾说明文字。
     */
    @Test
    void parseDraftsStripsCodeFenceAndSurroundingText() {
        List<OrdinaryNpcDraftVO> drafts = OrdinaryNpcService.parseDrafts(
                "以下是生成的居民：\n```json\n[{\"name\":\"铁柱\",\"occupation\":\"铁匠\"}]\n```\n完毕");
        assertEquals(1, drafts.size());
        assertEquals("铁柱", drafts.get(0).name());
    }

    /**
     * 居民草稿解析：字段截断兜底（超长名称截断到 50）。
     */
    @Test
    void parseDraftsTruncatesOverlongFields() {
        String longName = "名".repeat(80);
        List<OrdinaryNpcDraftVO> drafts = OrdinaryNpcService.parseDrafts(
                "[{\"name\":\"" + longName + "\",\"occupation\":\"农夫\"}]");
        assertEquals(1, drafts.size());
        assertEquals(50, drafts.get(0).name().length());
    }

    /**
     * 居民草稿解析：空输入/非法 JSON/缺名称 → 空列表。
     */
    @Test
    void parseDraftsHandlesEmptyAndInvalidInput() {
        assertTrue(OrdinaryNpcService.parseDrafts(null).isEmpty());
        assertTrue(OrdinaryNpcService.parseDrafts("").isEmpty());
        assertTrue(OrdinaryNpcService.parseDrafts("不是 JSON").isEmpty());
        assertTrue(OrdinaryNpcService.parseDrafts("[]").isEmpty());
        assertTrue(OrdinaryNpcService.parseDrafts("[{\"occupation\":\"铁匠\"}]").isEmpty());
    }

    /**
     * 居民草稿解析：输出被上限截断时，截断点之前已完整的居民必须救回。
     *
     * <p>真实事故：5 人一批撞上 16384 输出上限，整段 JSON 不可解析，旧实现返回 0 条，
     * 必需初始化步骤直接判失败。完整元素是可用的，不能因为尾巴断了就整批丢掉。</p>
     */
    @Test
    void parseDraftsSalvagesCompleteResidentsFromTruncatedArray() {
        String content = "[{\"name\":\"阿福\",\"occupation\":\"渔夫\"},"
                + "{\"name\":\"翠娘\",\"occupation\":\"店主\",\"dims\":{\"identity\":{\"social_class\":\"商户\"}}},"
                + "{\"name\":\"半截\",\"occupation\":\"冷库值";
        List<OrdinaryNpcDraftVO> drafts = OrdinaryNpcService.parseDrafts(content);
        assertEquals(2, drafts.size());
        assertEquals("阿福", drafts.get(0).name());
        assertEquals("翠娘", drafts.get(1).name());
    }

    /**
     * 居民草稿解析：花括号出现在字符串里不得切断元素（按字符串字面量跳过）。
     */
    @Test
    void parseDraftsSalvageIgnoresBracesInsideStrings() {
        String content = "[{\"name\":\"老周\",\"detail\":\"他说：“{这个} 不算数”\",\"occupation\":\"修船\"},"
                + "{\"name\":\"未完\",\"detail\":\"被";
        List<OrdinaryNpcDraftVO> drafts = OrdinaryNpcService.parseDrafts(content);
        assertEquals(1, drafts.size());
        assertEquals("老周", drafts.get(0).name());
        assertTrue(drafts.get(0).detail().contains("{这个}"));
    }

    /**
     * 居民草稿解析：整行记录漏写收尾括号时按行补齐，多条不得并成一段后整批丢光。
     *
 * <p>真实事故：5 人一批的回复每行都写全了 11 维与 {@code _sources}，却都漏掉
     * 最后的 {@code }}；旧实现把 5 行并进同一个缓冲区后判为语法错误，整批 0 条。</p>
     */
    @Test
    void parseDraftsRepairsRecordsMissingTailBrace() {
        String content = "{\"name\":\"陈阿桂\",\"age\":67,\"occupation\":\"船匠\","
                + "\"dims\":{\"identity\":{\"social_class\":\"镇上手艺人\"},"
                + "\"_sources\":{\"identity\":{\"kind\":\"MIXED\",\"module\":\"actor_profile\"}}}\n"
                + "{\"name\":\"陈阿宝\",\"age\":33,\"occupation\":\"渔民\","
                + "\"dims\":{\"identity\":{\"social_class\":\"船上人家\"},"
                + "\"_sources\":{\"identity\":{\"kind\":\"PERSONA\",\"module\":\"\"}}}";
        List<OrdinaryNpcDraftVO> drafts = OrdinaryNpcService.parseDrafts(content);
        assertEquals(2, drafts.size());
        assertEquals("陈阿桂", drafts.get(0).name());
        assertEquals(67, drafts.get(0).age());
        assertEquals("陈阿宝", drafts.get(1).name());
        assertEquals(33, drafts.get(1).age());
    }

    /**
     * 居民草稿解析：模型把 {@code _sources} 写进 {@code dims} 时归位到元素顶层，来源声明不得丢。
     */
    @Test
    void parseGeneratedResidentsHoistsSourcesWrittenInsideDims() {
        String content = "{\"name\":\"柳芸\",\"age\":25,"
                + "\"dims\":{\"identity\":{\"social_class\":\"外来散户\"},"
                + "\"_sources\":{\"identity\":{\"kind\":\"MIXED\",\"module\":\"actor_profile\"}}}}";
        List<OrdinaryNpcService.GeneratedResident> residents =
                OrdinaryNpcService.parseGeneratedResidents(content);
        assertEquals(1, residents.size());
        JsonNode persona = JsonMapper.builder().build().readTree(residents.get(0).personaJson());
        assertTrue(persona.has("_sources"), "来源声明必须回到元素顶层");
        assertFalse(persona.path("dims").has("_sources"), "dims 里不得残留 _sources");
        assertEquals("actor_profile", persona.path("_sources").path("identity").path("module").asText());
        assertEquals("外来散户", persona.path("dims").path("identity").path("social_class").asText());
    }

    /**
     * 居民草稿解析：属性名漏写首个引号（{@code ,self_efficacy":}）时补引号，不得整条作废。
     */
    @Test
    void parseDraftsRepairsPropertyMissingOpeningQuote() {
        String content = "{\"name\":\"陆秀英\",\"age\":33,"
                + "\"dims\":{\"ability\":{\"talents\":[\"手感辨丝\"],self_efficacy\":{\"养蚕缫丝\":4},"
                + "\"literacy\":\"能看简单契据\"}}}";
        List<OrdinaryNpcService.GeneratedResident> residents =
                OrdinaryNpcService.parseGeneratedResidents(content);
        assertEquals(1, residents.size());
        assertEquals("陆秀英", residents.get(0).draft().name());
        assertTrue(residents.get(0).personaJson().contains("\"self_efficacy\""), "键名必须复原");
    }

    /**
     * 居民草稿解析：属性名前多写一个数组左括号（{@code ,["dialect":}）时删掉该括号。
     */
    @Test
    void parseDraftsRepairsStrayArrayBracketBeforeKey() {
        String content = "{\"name\":\"陈阿松\",\"age\":24,"
                + "\"dims\":{\"voice\":{\"catchphrases\":[\"差一截呢\"],[\"dialect\":\"青溪镇土白\"}}}";
        List<OrdinaryNpcDraftVO> drafts = OrdinaryNpcService.parseDrafts(content);
        assertEquals(1, drafts.size());
        assertEquals("陈阿松", drafts.get(0).name());
    }

    /**
     * 居民解析：真正被截断的记录不得靠补括号伪造成完整档案（只补齐漏写收尾的这一类）。
     */
    @Test
    void parseDraftsDoesNotFabricateResidentFromRecordCutBeforeTail() {
        String content = "{\"name\":\"阿福\",\"dims\":{\"identity\":{\"social_class\":\"农户\"}},";
        assertTrue(OrdinaryNpcService.parseDrafts(content).isEmpty());
    }

    // ==================== 字段字典拟定解析（parseFieldDict） ====================

    /**
     * 字段字典解析：主/次分类字段 + 种族两级 / 归属 / 职业字段树。
     */
    @Test
    void parseFieldDictReadsClassificationAndFieldTree() {
        String content = "{\"classification\":{\"primary\":\"race\",\"secondary\":\"affiliation\"},"
                + "\"fields\":{"
                + "\"race\":[{\"level1\":\"人族\",\"level2\":\"汉族\",\"source\":\"世界观【种族】\"},"
                + "{\"level1\":\"妖精\",\"level2\":\"猫妖\",\"source\":\"世界观【种族】猫妖\"}],"
                + "\"affiliation\":[{\"level1\":\"临江渔村\",\"source\":\"世界观【势力】\"}],"
                + "\"occupation\":[{\"level1\":\"渔夫\",\"source\":\"世界观【职业】\"}]}}";
        FieldDictPreviewVO p = OrdinaryNpcService.parseFieldDict(content);
        assertEquals("race", p.primaryField());
        assertEquals("affiliation", p.secondaryField());
        assertEquals(2, p.fields().get(OrdinaryNpcService.FIELD_RACE).size());
        assertEquals("汉族", p.fields().get(OrdinaryNpcService.FIELD_RACE).get(0).level2());
        assertEquals("猫妖", p.fields().get(OrdinaryNpcService.FIELD_RACE).get(1).level2());
        assertEquals("临江渔村", p.fields().get(OrdinaryNpcService.FIELD_AFFILIATION).get(0).level1());
        assertEquals("渔夫", p.fields().get(OrdinaryNpcService.FIELD_OCCUPATION).get(0).level1());
        // 三个字段列表始终存在（空输入也返回空列表）
        assertEquals(3, p.fields().size());
    }

    /**
     * 字段字典解析：种族同 level1 不同 level2 不去重；同 level1+level2 去重。
     */
    @Test
    void parseFieldDictDeduplicatesByLevel1AndLevel2() {
        String content = "{\"fields\":{\"race\":["
                + "{\"level1\":\"人族\",\"level2\":\"汉族\",\"source\":\"a\"},"
                + "{\"level1\":\"人族\",\"level2\":\"汉族\",\"source\":\"b\"},"
                + "{\"level1\":\"人族\",\"level2\":\"回族\",\"source\":\"c\"}]}}";
        FieldDictPreviewVO p = OrdinaryNpcService.parseFieldDict(content);
        List<FieldDictVO> races = p.fields().get(OrdinaryNpcService.FIELD_RACE);
        assertEquals(2, races.size());
        assertEquals("汉族", races.get(0).level2());
        assertEquals("回族", races.get(1).level2());
    }

    /**
     * 字段字典解析：主/次字段归一（大小写/空白容错）、非法字段忽略；缺出处补默认文案。
     */
    @Test
    void parseFieldDictNormalizesFieldsAndDefaultsSource() {
        String content = "{\"classification\":{\"primary\":\" Race \",\"secondary\":\"occupation\"},"
                + "\"fields\":{\"race\":[{\"level1\":\"人族\",\"level2\":\"汉族\"}]}}";
        FieldDictPreviewVO p = OrdinaryNpcService.parseFieldDict(content);
        assertEquals("race", p.primaryField());
        assertEquals("occupation", p.secondaryField());
        assertEquals("取自世界观设定", p.fields().get(OrdinaryNpcService.FIELD_RACE).get(0).source());
    }

    /**
     * 字段字典解析：非 race 字段的 level2 忽略；空/非法输入返回三空列表。
     */
    @Test
    void parseFieldDictIgnoresLevel2ForNonRaceAndHandlesEmpty() {
        String content = "{\"fields\":{\"affiliation\":[{\"level1\":\"会馆\",\"level2\":\"无关二级\",\"source\":\"s\"}]}}";
        FieldDictPreviewVO p = OrdinaryNpcService.parseFieldDict(content);
        assertNull(p.fields().get(OrdinaryNpcService.FIELD_AFFILIATION).get(0).level2());
        FieldDictPreviewVO empty = OrdinaryNpcService.parseFieldDict("");
        assertTrue(empty.fields().get(OrdinaryNpcService.FIELD_RACE).isEmpty());
        FieldDictPreviewVO junk = OrdinaryNpcService.parseFieldDict("不是 JSON");
        assertTrue(junk.fields().get(OrdinaryNpcService.FIELD_OCCUPATION).isEmpty());
    }

    // ==================== 字段字典兜底（buildFallbackFieldDict） ====================

    /**
     * 兜底字段字典：种族/归属/职业都取自角色名册，多值职业按标点拆开，「无固定归属」不进入候选。
     */
    @Test
    void buildFallbackFieldDictUsesCharacterRoster() {
        ActorCharacter elder = new ActorCharacter();
        elder.setName("沈伯年");
        elder.setTitle("族长");
        elder.setRace("人类");
        elder.setAffiliation("沈氏宗族，长老会");
        elder.setOccupation("族长，渠簿保管人");
        ActorCharacter midwife = new ActorCharacter();
        midwife.setName("周桂芝");
        midwife.setTitle("接生婆");
        midwife.setRace("人类");
        midwife.setAffiliation("无固定归属");
        midwife.setOccupation("接生婆");

        FieldDictPreviewVO preview = OrdinaryNpcService.buildFallbackFieldDict(List.of(elder, midwife));

        assertEquals(OrdinaryNpcService.FIELD_AFFILIATION, preview.primaryField());
        assertEquals(OrdinaryNpcService.FIELD_OCCUPATION, preview.secondaryField());
        assertEquals(1, preview.fields().get(OrdinaryNpcService.FIELD_RACE).size());
        List<String> affiliations = preview.fields().get(OrdinaryNpcService.FIELD_AFFILIATION)
                .stream().map(FieldDictVO::level1).toList();
        assertTrue(affiliations.contains("沈氏宗族"));
        assertTrue(affiliations.contains("长老会"));
        assertFalse(affiliations.contains("无固定归属"));
        List<String> occupations = preview.fields().get(OrdinaryNpcService.FIELD_OCCUPATION)
                .stream().map(FieldDictVO::level1).toList();
        assertTrue(occupations.contains("渠簿保管人"));
        assertTrue(occupations.contains("接生婆"));
    }

    /**
     * 兜底字段字典：没有角色时也要给出可用的最低值，不能返回空字典把居民生成卡死。
     */
    @Test
    void buildFallbackFieldDictNeverReturnsEmptyFields() {
        FieldDictPreviewVO preview = OrdinaryNpcService.buildFallbackFieldDict(List.of());
        assertEquals(3, OrdinaryNpcService.dictSize(preview));
        assertEquals(1, preview.fields().get(OrdinaryNpcService.FIELD_RACE).size());
        assertEquals(1, preview.fields().get(OrdinaryNpcService.FIELD_AFFILIATION).size());
        assertEquals(1, preview.fields().get(OrdinaryNpcService.FIELD_OCCUPATION).size());
    }

    // ==================== 字段字典清洗（cleanFieldDict） ====================

    /**
     * 字段字典清洗：去空白、跳过空一级值、去重；非 race 字段 level2 清空。
     * 注意：cleanFieldDict 按固定字段名（race/affiliation/occupation）读分组，map key 不归一。
     */
    @Test
    void cleanFieldDictTrimsNormalizesAndDeduplicates() {
        Map<String, List<FieldDictVO>> raw = new LinkedHashMap<>();
        raw.put("race", List.of(
                new FieldDictVO("race", " 人族 ", " 汉族 ", "a"),
                new FieldDictVO("race", "人族", "汉族", "b"),
                new FieldDictVO("race", "  ", "x", "c")));
        raw.put("affiliation", List.of(new FieldDictVO("affiliation", "会馆", "无关二级", "d")));
        Map<String, List<FieldDictVO>> cleaned = OrdinaryNpcService.cleanFieldDict(raw);
        assertEquals(1, cleaned.get(OrdinaryNpcService.FIELD_RACE).size());
        assertEquals("人族", cleaned.get(OrdinaryNpcService.FIELD_RACE).get(0).level1());
        assertEquals("汉族", cleaned.get(OrdinaryNpcService.FIELD_RACE).get(0).level2());
        assertEquals(1, cleaned.get(OrdinaryNpcService.FIELD_AFFILIATION).size());
        assertEquals("会馆", cleaned.get(OrdinaryNpcService.FIELD_AFFILIATION).get(0).level1());
        // 非 race 字段 level2 被清空
        assertNull(cleaned.get(OrdinaryNpcService.FIELD_AFFILIATION).get(0).level2());
    }

    /**
     * 字段字典清洗：null 输入返回三空列表；非法字段名忽略。
     */
    @Test
    void cleanFieldDictHandlesNullAndUnknownFields() {
        Map<String, List<FieldDictVO>> cleaned = OrdinaryNpcService.cleanFieldDict(null);
        assertEquals(3, cleaned.size());
        assertTrue(cleaned.get(OrdinaryNpcService.FIELD_RACE).isEmpty());
        Map<String, List<FieldDictVO>> raw = Map.of("bogus", List.of(new FieldDictVO("bogus", "x", null, "s")));
        assertTrue(OrdinaryNpcService.cleanFieldDict(raw).get(OrdinaryNpcService.FIELD_OCCUPATION).isEmpty());
    }

    // ==================== 多字段筛选匹配（match） ====================

    /** 构造带基本档案的 NPC（包私有静态方法级辅助） */
    private static ActorCharacter npc(String name, String gender, String race, String subRace, Integer age,
                                        String affiliation, String occupation, String location, String detail) {
        ActorCharacter n = new ActorCharacter();
        n.setName(name);
        n.setGender(gender);
        n.setRace(race);
        n.setSubRace(subRace);
        n.setAge(age);
        n.setAffiliation(affiliation);
        n.setOccupation(occupation);
        n.setLocation(location);
        n.setDetail(detail);
        return n;
    }

    /**
     * 筛选匹配：各字段精确匹配（性别/种族/次级种族/归属/职业/所在地）。
     */
    @Test
    void matchFiltersByAllFields() {
        ActorCharacter n = npc("阿福", "男", "人族", "汉族", 28, "临江渔村", "渔夫", "临江码头", "世代打渔");
        assertTrue(OrdinaryNpcService.match(n, q("gender", "男")));
        assertTrue(OrdinaryNpcService.match(n, q("race", "人族")));
        assertTrue(OrdinaryNpcService.match(n, q("subRace", "汉族")));
        assertTrue(OrdinaryNpcService.match(n, q("affiliation", "临江渔村")));
        assertTrue(OrdinaryNpcService.match(n, q("occupation", "渔夫")));
        assertTrue(OrdinaryNpcService.match(n, q("location", "临江码头")));
        assertFalse(OrdinaryNpcService.match(n, q("race", "妖精")));
        assertFalse(OrdinaryNpcService.match(n, q("subRace", "猫妖")));
    }

    /**
     * 筛选匹配：年龄区间（含边界）+ 关键词（命中名称/种族/次级种族/归属/职业/地点/详情）。
     */
    @Test
    void matchFiltersByAgeRangeAndKeyword() {
        ActorCharacter n = npc("阿福", "男", "人族", "汉族", 28, "临江渔村", "渔夫", "临江码头", "世代打渔");
        assertTrue(OrdinaryNpcService.match(n, q("ageMin", 28, "ageMax", 30)));
        assertTrue(OrdinaryNpcService.match(n, q("ageMin", 28, "ageMax", 28)));
        assertFalse(OrdinaryNpcService.match(n, q("ageMin", 29, "ageMax", 30)));
        assertFalse(OrdinaryNpcService.match(n, q("ageMin", 10, "ageMax", 27)));
        assertTrue(OrdinaryNpcService.match(n, q("keyword", "阿福")));
        assertFalse(OrdinaryNpcService.match(n, q("keyword", "猫"))); // 未命中
        assertTrue(OrdinaryNpcService.match(n, q("keyword", "打渔")));
        assertTrue(OrdinaryNpcService.match(n, q("keyword", "码头")));
    }

    /**
     * 筛选匹配：null 查询全放行；空过滤值不筛；null 实体字段按空串处理。
     */
    @Test
    void matchHandlesNullQueryAndBlankFilters() {
        ActorCharacter n = npc("阿福", null, "人族", null, null, null, null, null, null);
        assertTrue(OrdinaryNpcService.match(n, null));
        assertTrue(OrdinaryNpcService.match(n, new OrdinaryNpcService.NpcQuery(null, null, null, null, null,
                null, "", null, null, null, null)));
        assertFalse(OrdinaryNpcService.match(n, new OrdinaryNpcService.NpcQuery("女", null, null, null, null,
                null, null, null, null, null, null)));
        // 空实体字段被过滤值精确匹配时不通过（null → 空串 ≠ 过滤值）
        assertFalse(OrdinaryNpcService.match(n, q("affiliation", "临江渔村")));
    }

    // ==================== 排序（sorter） ====================

    /**
     * 排序：白名单字段 asc/desc；null 值恒排最后（asc/desc 均如此，稳定排序）。
     * 每个场景用新列表（避免稳定排序受上一场景残留顺序影响）。
     */
    @Test
    void sorterSortsByWhitelistedFieldAndDirection() {
        ActorCharacter a = npc("阿福", "男", "人族", "汉族", 28, "临江渔村", "渔夫", "临江码头", "");
        ActorCharacter b = npc("翠娘", "女", "妖精", "猫妖", 35, "会馆", "商贩", "集市", "");
        ActorCharacter c = npc("铁柱", "男", "人族", "汉族", null, "临江渔村", "铁匠", "铁匠铺", "");

        // 按年龄 asc：28、35、null（null 排最后）
        List<ActorCharacter> l1 = new ArrayList<>(List.of(b, a, c));
        l1.sort(OrdinaryNpcService.sorter(q("sortBy", "age", "sortDir", "asc")));
        assertEquals("阿福", l1.get(0).getName());
        assertEquals("翠娘", l1.get(1).getName());
        assertEquals("铁柱", l1.get(2).getName());

        // 按年龄 desc：35、28、null（null 仍排最后）
        List<ActorCharacter> l2 = new ArrayList<>(List.of(a, b, c));
        l2.sort(OrdinaryNpcService.sorter(q("sortBy", "age", "sortDir", "desc")));
        assertEquals("翠娘", l2.get(0).getName());
        assertEquals("阿福", l2.get(1).getName());
        assertEquals("铁柱", l2.get(2).getName());

        // 按名称 asc（Java String.compareTo 按 UTF-16 码点：翠 U+7FE0 < 铁 U+94C1 < 阿 U+963F）
        List<ActorCharacter> l3 = new ArrayList<>(List.of(a, b, c));
        l3.sort(OrdinaryNpcService.sorter(q("sortBy", "name", "sortDir", "asc")));
        assertEquals("翠娘", l3.get(0).getName());
        assertEquals("铁柱", l3.get(1).getName());
        assertEquals("阿福", l3.get(2).getName());

        // 按归属 asc（临江渔村 U+4E34 < 会馆 U+4F1A；同值稳定：阿福、铁柱均在翠娘前）
        List<ActorCharacter> l4 = new ArrayList<>(List.of(b, a, c));
        l4.sort(OrdinaryNpcService.sorter(q("sortBy", "affiliation")));
        assertEquals("阿福", l4.get(0).getName());
        assertEquals("铁柱", l4.get(1).getName());
        assertEquals("翠娘", l4.get(2).getName());

        // 按种族 desc（妖 U+5996 > 人 U+4EBA → 妖精在前；同值稳定：阿福、铁柱人族）
        List<ActorCharacter> l5 = new ArrayList<>(List.of(a, b, c));
        l5.sort(OrdinaryNpcService.sorter(q("sortBy", "race", "sortDir", "desc")));
        assertEquals("翠娘", l5.get(0).getName());
        assertEquals("阿福", l5.get(1).getName());
        assertEquals("铁柱", l5.get(2).getName());

        // 默认按 id asc（null 查询 / 非法字段）
        ActorCharacter x = new ActorCharacter();
        x.setId(5L);
        x.setName("x");
        ActorCharacter y = new ActorCharacter();
        y.setId(2L);
        y.setName("y");
        List<ActorCharacter> ids = List.of(x, y);
        List<ActorCharacter> sorted = ids.stream().sorted(OrdinaryNpcService.sorter(null)).toList();
        assertEquals(2L, sorted.get(0).getId());
        assertEquals(5L, sorted.get(1).getId());
    }

    // ==================== 字段取值 / 分组概况（fieldValue / fieldGroupOverview） ====================

    /**
     * 字段取值：race/affiliation/occupation 归一；空值按「未分类/未知职业」；非法字段返回未分类。
     */
    @Test
    void fieldValueNormalizesByField() {
        ActorCharacter n = npc("阿福", null, " 人族 ", null, null, " 临江渔村 ", null, null, null);
        assertEquals("人族", OrdinaryNpcService.fieldValue(n, OrdinaryNpcService.FIELD_RACE));
        assertEquals("临江渔村", OrdinaryNpcService.fieldValue(n, OrdinaryNpcService.FIELD_AFFILIATION));
        assertEquals("未知职业", OrdinaryNpcService.fieldValue(n, OrdinaryNpcService.FIELD_OCCUPATION));
        assertEquals("未分类", OrdinaryNpcService.fieldValue(n, "bogus"));
    }

    /**
     * 分组概况：按分类字段分组，输出含组名与人数。
     */
    @Test
    void fieldGroupOverviewGroupsByField() {
        ActorCharacter a = npc("阿福", null, "人族", "汉族", null, "临江渔村", "渔夫", null, null);
        ActorCharacter b = npc("阿贵", null, "人族", "回族", null, "临江渔村", "农夫", null, null);
        ActorCharacter c = npc("猫娘", null, "妖精", "猫妖", null, "会馆", "侍女", null, null);
        String ov = OrdinaryNpcService.fieldGroupOverview(List.of(a, b, c), OrdinaryNpcService.FIELD_RACE);
        assertTrue(ov.contains("人族"));
        assertTrue(ov.contains("共 2 人"));
        assertTrue(ov.contains("妖精"));
        assertTrue(ov.contains("共 1 人"));
        // 次级种族构成出现在概况中
        assertTrue(ov.contains("汉族"));
        assertTrue(ov.contains("猫妖"));
        // 未配置字段返回提示
        assertTrue(OrdinaryNpcService.fieldGroupOverview(List.of(a), null).contains("未配置"));
    }

    // ==================== 项目级调度解析（parseProjectSchedule） ====================

    /**
     * 项目级调度解析：summary + 主分类分组指令（primaryGroups）+ 归属指令（affiliations）。
     */
    @Test
    void parseProjectScheduleReadsSummaryGroupsAndAffiliations() {
        String content = "{\"summary\":\"人族午后集会游行，妖精集市设摊待客。\","
                + "\"primaryGroups\":[{\"group\":\"人族\",\"directive\":\"午后集会游行\"},"
                + "{\"group\":\"妖精\",\"directive\":\"集市设摊待客\"}],"
                + "\"affiliations\":[{\"affiliation\":\"临江渔村\",\"directive\":\"渔汛出船\"},"
                + "{\"affiliation\":\"会馆\",\"directive\":\"维持秩序\"}]}";
        OrdinaryNpcService.ProjectSchedule plan = OrdinaryNpcService.parseProjectSchedule(content);
        assertEquals("人族午后集会游行，妖精集市设摊待客。", plan.summary());
        assertEquals(2, plan.primaryGroups().size());
        assertEquals("人族", plan.primaryGroups().get(0).group());
        assertEquals("午后集会游行", plan.primaryGroups().get(0).directive());
        assertEquals(2, plan.affiliations().size());
        assertEquals("会馆", plan.affiliations().get(1).affiliation());
        assertEquals("维持秩序", plan.affiliations().get(1).directive());
    }

    /**
     * 项目级调度解析：缺组名/指令的项跳过；非法 JSON 抛中文异常。
     */
    @Test
    void parseProjectScheduleSkipsIncompleteAndThrowsOnInvalid() {
        String content = "{\"summary\":\"s\","
                + "\"primaryGroups\":[{\"group\":\"人族\",\"directive\":\"\"},"
                + "{\"group\":\"\",\"directive\":\"d\"},{\"group\":\"妖精\",\"directive\":\"设摊\"}],"
                + "\"affiliations\":[]}";
        OrdinaryNpcService.ProjectSchedule plan = OrdinaryNpcService.parseProjectSchedule(content);
        assertEquals(1, plan.primaryGroups().size());
        assertEquals("妖精", plan.primaryGroups().get(0).group());
        assertTrue(plan.affiliations().isEmpty());
        assertThrows(BizException.class, () -> OrdinaryNpcService.parseProjectSchedule("不是 JSON"));
    }

    // ==================== 年龄计划（按分档生成 + 越界校正） ====================

    /**
     * 整批计划覆盖全部名额；单人补齐沿用同一批计划里该位置的年龄，而不是另起一个成年槽位。
     */
    @Test
    void residentAgePlanCoversBatchAndKeepsSingleSlotInPlace() {
        com.holzyn.actor.shared.util.AgeDemography.Plan batch =
                OrdinaryNpcService.residentAgePlan(11L, 5, 1, -1);
        assertEquals(5, batch.size(), batch.summary());
        for (int i = 0; i < 5; i++) {
            com.holzyn.actor.shared.util.AgeDemography.Plan one =
                    OrdinaryNpcService.residentAgePlan(11L, 5, 1, i);
            assertEquals(1, one.size());
            assertEquals(batch.slots().get(i).age(), one.slots().get(0).age(),
                    "单人补齐必须落回原批计划的第 " + i + " 位");
            assertEquals(batch.slots().get(i).cohort(), one.slots().get(0).cohort());
        }
        // 越界槽位按批内取模：补齐第 7 位等于第 2 位（5 人一批）
        assertEquals(batch.slots().get(2).age(),
                OrdinaryNpcService.residentAgePlan(11L, 5, 1, 7).slots().get(0).age());
    }

    /**
     * 全员写成中年时只把越界的那几位拉回带内，带内年龄与档案原文一律不动。
     */
    @Test
    void alignAgesToPlanRewritesOnlyOutOfBandResidents() {
        com.holzyn.actor.shared.util.AgeDemography.Plan plan =
                OrdinaryNpcService.residentAgePlan(11L, 5, 1, -1);
        List<OrdinaryNpcService.GeneratedResident> residents = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            residents.add(resident("居民" + i, 45));
        }
        List<OrdinaryNpcService.GeneratedResident> aligned =
                OrdinaryNpcService.alignAgesToPlan(residents, plan, 1);
        assertEquals(plan.size(), aligned.size());
        for (int i = 0; i < aligned.size(); i++) {
            int age = aligned.get(i).draft().age();
            assertTrue(plan.band(i).contains(age), "第 " + i + " 位仍在带外：" + age);
            assertNotNull(aligned.get(i).personaJson(), "档案原文必须保留");
        }
        // 已经合规的批次原样返回（同一个列表实例）
        List<OrdinaryNpcService.GeneratedResident> compliant = new ArrayList<>();
        for (int i = 0; i < plan.size(); i++) {
            compliant.add(resident("合规" + i, plan.slots().get(i).age()));
        }
        assertSame(compliant, OrdinaryNpcService.alignAgesToPlan(compliant, plan, 1));
    }

    private static OrdinaryNpcService.GeneratedResident resident(String name, int age) {
        return new OrdinaryNpcService.GeneratedResident(new OrdinaryNpcDraftVO(name, "男", "人族", "汉族", age,
                "临江渔村", "临江码头", "渔夫", "世代打渔的青年"), "{\"schema_version\":2,\"dims\":{}}");
    }

    // ==================== 补位年龄带（alignAgesToSlots / clampToSlot） ====================

    /**
     * 补位批次按槽位年龄带校正：越上界压回上界、越下界抬到下界，档案原文必须保留。
     */
    @Test
    void alignAgesToSlotsClampsEveryPersonIntoTheirBand() {
        List<RelationSlotView> slots = List.of(
                new RelationSlotView(1L, "芦知潮", 43, "female", "PARENT", "母亲", "female",
                        46, 59, null, null, null, null, false),
                new RelationSlotView(2L, "芦知潮", 43, "female", "CHILD", "儿子", "male",
                        18, 29, null, null, null, null, false));
        List<OrdinaryNpcService.GeneratedResident> residents =
                new ArrayList<>(List.of(resident("周氏", 30), resident("阿沅", 45)));

        List<OrdinaryNpcService.GeneratedResident> aligned =
                OrdinaryNpcService.alignAgesToSlots(residents, slots, 1);

        assertEquals(46, aligned.get(0).draft().age(), "低于下界的母亲抬到 46");
        assertEquals(29, aligned.get(1).draft().age(), "高于上界的儿子压到 29");
        assertNotNull(aligned.get(0).personaJson(), "档案原文必须保留");
    }

    /**
     * 已合规的补位批次原样返回，空槽位/空列表不抛异常。
     */
    @Test
    void alignAgesToSlotsKeepsCompliantAgesAndToleratesEmptyInput() {
        List<RelationSlotView> slots = List.of(new RelationSlotView(1L, "芦知潮", 43, "female", "PARENT",
                "母亲", "female", 46, 59, null, null, null, null, false));
        List<OrdinaryNpcService.GeneratedResident> compliant =
                new ArrayList<>(List.of(resident("周氏", 52)));

        assertSame(compliant, OrdinaryNpcService.alignAgesToSlots(compliant, slots, 1));
        assertSame(compliant, OrdinaryNpcService.alignAgesToSlots(compliant, List.of(), 1));
        assertSame(compliant, OrdinaryNpcService.alignAgesToSlots(compliant, null, 1));
    }

    /**
     * 缺年龄取带下界，缺带按 18–70 兜底，带倒挂时不改原值。
     */
    @Test
    void clampToSlotHandlesMissingBounds() {
        RelationSlotView banded = new RelationSlotView(1L, "锚点", 40, null, "PARENT", "母亲", null,
                46, 59, null, null, null, null, false);
        RelationSlotView open = new RelationSlotView(2L, "锚点", 40, null, "FRIEND", "旧识", null,
                null, null, null, null, null, null, false);
        RelationSlotView broken = new RelationSlotView(3L, "锚点", 40, null, "FRIEND", "旧识", null,
                50, 40, null, null, null, null, false);

        assertEquals(46, OrdinaryNpcService.clampToSlot(null, banded));
        assertEquals(59, OrdinaryNpcService.clampToSlot(70, banded));
        assertEquals(18, OrdinaryNpcService.clampToSlot(10, open), "无带时按 18 兜底");
        assertEquals(70, OrdinaryNpcService.clampToSlot(90, open), "无带时按 70 兜底");
        assertEquals(45, OrdinaryNpcService.clampToSlot(45, broken), "倒挂的带不改原值");
        assertNull(OrdinaryNpcService.clampToSlot(null, null));
    }

    /** 构造 NpcQuery（字段名-值键值对，自动映射记录字段） */
    private static OrdinaryNpcService.NpcQuery q(Object... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), String.valueOf(kv[i + 1]));
        }
        return new OrdinaryNpcService.NpcQuery(
                m.get("gender"),
                m.get("race"),
                m.get("subRace"),
                m.get("affiliation"),
                m.get("occupation"),
                m.get("location"),
                m.get("keyword"),
                m.get("ageMin") == null ? null : Integer.parseInt(m.get("ageMin")),
                m.get("ageMax") == null ? null : Integer.parseInt(m.get("ageMax")),
                m.get("sortBy"),
                m.get("sortDir"));
    }
}
