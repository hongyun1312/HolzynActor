package com.holzyn.actor.domain.growth.genetic;

import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.persona.PersonaJson;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.kernel.DeterministicRandom;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 基因建档幂等性回归（{@code uk_growth_genome_ref}）。
 *
 * <p><b>守护的缺陷</b>：{@link GenomeService#ensureInferred} 的方法注释写着「幂等，已有行直接返回」，
 * 但实现里无条件 {@code save(new ActorGrowthGenome())}。家族建档一次遍历里同一角色出现两次时
 * （多来源合并的角色清单），第二次插入就撞 {@code per.growth_genome(project_id, npc_ref)} 唯一索引：
 * 实测日志是「基因建档失败（跳过）: ref=npc:8 / npc:36」+ 两条 HHH000247 唯一约束告警，
 * 该角色的基因只剩第一次写入的那份，且失败信息淹没在 N 条告警里。</p>
 *
 * <p>口径：已有可用行 → 原样回读（<b>不能重算覆盖</b>，否则父母重组出来的继承行会被推断值冲掉）；
 * 行存在但内容为空 → 就地补齐这一行；无行 → 插一行。</p>
 */
class GenomeServiceIdempotencyTest {

    private static final long PROJECT = 435L;
    private static final long CHARACTER = 36L;
    private static final String REF = "npc:36";

    private final ActorGrowthGenomeRepository repo = mock(ActorGrowthGenomeRepository.class);
    private final PersonaService persona = mock(PersonaService.class);
    private final DeterministicRandom random = mock(DeterministicRandom.class);

    private GenomeService service() {
        when(random.randomOf(anyLong())).thenAnswer(inv -> new Random((Long) inv.getArgument(0)));
        return new GenomeService(repo, persona, new GrowthProperties(), random);
    }

    /** 已有可用基因行：直接回读，绝不再次落库（再次落库就是唯一索引冲突）。 */
    @Test
    void existingGenomeRowIsReturnedWithoutSavingAgain() {
        ActorGrowthGenome row = row(9L, genomeJson());
        when(repo.findByProjectIdAndNpcRef(PROJECT, REF)).thenReturn(Optional.of(row));

        GenomeData data = service().ensureInferred(PROJECT, character());

        assertNotNull(data, "已有行应回读出基因组而不是返回 null");
        verify(repo, never()).save(any());
    }

    /** 行存在但内容为空：就地补齐同一行（保留主键），不新插一行。 */
    @Test
    void blankGenomeRowIsFilledInPlace() {
        ActorGrowthGenome row = row(9L, " ");
        when(repo.findByProjectIdAndNpcRef(PROJECT, REF)).thenReturn(Optional.of(row));

        service().ensureInferred(PROJECT, character());

        verify(repo).save(same(row));
        assertEquals(9L, row.getId(), "沿用既有行的主键");
        assertFalse(row.getGeneLociJson().isBlank(), "空行应被补齐");
        assertEquals(GenomeService.SOURCE_INFERRED, row.getSource());
    }

    /** 无行才插入，且只插一次。 */
    @Test
    void missingGenomeRowIsInsertedOnce() {
        when(repo.findByProjectIdAndNpcRef(PROJECT, REF)).thenReturn(Optional.empty());

        service().ensureInferred(PROJECT, character());

        ArgumentCaptor<ActorGrowthGenome> captor = ArgumentCaptor.forClass(ActorGrowthGenome.class);
        verify(repo).save(captor.capture());
        assertNull(captor.getValue().getId(), "新行由数据库分配主键");
        assertEquals(REF, captor.getValue().getNpcRef());
        assertEquals(PROJECT, captor.getValue().getProjectId());
        assertEquals(GenomeService.SOURCE_INFERRED, captor.getValue().getSource());
    }

    /** 造一行基因档案。 */
    private static ActorGrowthGenome row(Long id, String json) {
        ActorGrowthGenome row = new ActorGrowthGenome();
        row.setId(id);
        row.setProjectId(PROJECT);
        row.setNpcRef(REF);
        row.setGeneLociJson(json);
        row.setSource(GenomeService.SOURCE_INHERITED);
        return row;
    }

    /** 一份能反序列化的基因组 JSON（用生产同一套映射生成）。 */
    private static String genomeJson() {
        Map<String, Double> ocean = new LinkedHashMap<>();
        for (String key : GeneticLoci.oceanKeys()) {
            ocean.put(key, 0.5);
        }
        GenomeData genome = MendelianRecombinator.inferGenome(ocean, new Random(7));
        try {
            return PersonaJson.mapper().writeValueAsString(genome);
        } catch (Exception e) {
            throw new IllegalStateException("测试基因组序列化失败", e);
        }
    }

    /** 只带身份的最小角色视图（其余列由 OCEAN 缺省兜底）。 */
    private static NpcDiagnosticView character() {
        return new NpcDiagnosticView(CHARACTER, PROJECT, "礁石", "common", null, null, null, "男",
                null, null, null, null, 30, null, "adult", null, 1, 0, 1, 0, null, null, null, null,
                null, null, 0);
    }
}
