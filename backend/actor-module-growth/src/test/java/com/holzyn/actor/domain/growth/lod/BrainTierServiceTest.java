package com.holzyn.actor.domain.growth.lod;

import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.stage.GrowthStage;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.CharacterCommandPort;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 认知 LOD 档位单元测试（O6 轨道 G2）。
 * <p>职责：默认档语义（special=focus / common=ambient / DECEASED=dormant）、
 * 手动覆盖优先、升档条件（重要度 ≥4 → focus）、档位持久化与升档清单返回。</p>
 * <p><b></b>：被测类改走契约——读行 P108 `NpcDiagnosticsPort`、读关系 P01、
 * 写档位 P04 `CharacterCommandPort`。因此「持久化」的断言从「改夹具实体上的值」
 * 变成「端口收到 applyBrainTier(id, tier)」——夹具是不可变 record，本来也不该被改写。</p>
 */
@ExtendWith(MockitoExtension.class)
class BrainTierServiceTest {

    @Mock
    private NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock
    private CharacterQueryPort characterQueryPort;
    @Mock
    private CharacterCommandPort characterCommandPort;
    @Mock
    private com.holzyn.actor.shared.port.world.WorldEventQueryPort eventRepository;
    @Mock
    private CameraDistanceProvider cameraDistanceProvider;

    private GrowthProperties properties;
    private BrainTierService service;

    @BeforeEach
    void setUp() {
        properties = new GrowthProperties();
        service = new BrainTierService(npcDiagnosticsPort, characterQueryPort, characterCommandPort,
                eventRepository, properties, cameraDistanceProvider);
    }

    /** 角色行夹具（只填定档关心的列）。 */
    private NpcDiagnosticView ch(Long id, String type, String stage, Integer importance, Integer locationId) {
        return view(id, type, stage, importance, locationId, null);
    }

    /** 带既有档位的夹具（用于「档位是否变化」的分支）。 */
    private NpcDiagnosticView ch(Long id, String type, String stage, Integer importance, Integer locationId,
                                 String brainTier) {
        return view(id, type, stage, importance, locationId, brainTier);
    }

    private NpcDiagnosticView view(Long id, String type, String stage, Integer importance, Integer locationId,
                                   String brainTier) {
        return new NpcDiagnosticView(id, 1L, "角色" + id, type, null, null, null, null, null, null, null, null,
                null, null, stage, brainTier, importance, 0, 1, 1, null, null, null,
                locationId == null ? null : locationId.longValue(), null, null, 0);
    }

    @Test
    @DisplayName("默认档位：special=focus / common=ambient / DECEASED=dormant")
    void defaultTiers() {
        when(npcDiagnosticsPort.characterOf(1L)).thenReturn(ch(1L, "special", "PRIME", 3, null));
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(ch(2L, "common", "YOUTH", 2, null));
        when(npcDiagnosticsPort.characterOf(3L))
                .thenReturn(ch(3L, "common", GrowthStage.DECEASED.name(), 2, null));
        assertEquals(BrainTierService.TIER_FOCUS, service.tierOf(1L, "npc:1"));
        assertEquals(BrainTierService.TIER_AMBIENT, service.tierOf(1L, "npc:2"));
        assertEquals(BrainTierService.TIER_DORMANT, service.tierOf(1L, "npc:3"), "已故不消费认知投入");
    }

    @Test
    @DisplayName("手动覆盖优先于计算档位；null 清除覆盖")
    void overridePriority() {
        when(npcDiagnosticsPort.characterOf(4L)).thenReturn(ch(4L, "common", "YOUTH", 2, null));
        assertEquals(BrainTierService.TIER_AMBIENT, service.tierOf(1L, "npc:4"));
        service.setOverride("npc:4", BrainTierService.TIER_FOCUS);
        assertEquals(BrainTierService.TIER_FOCUS, service.tierOf(1L, "npc:4"));
        service.setOverride("npc:4", null);
        assertEquals(BrainTierService.TIER_AMBIENT, service.tierOf(1L, "npc:4"));
    }

    @Test
    @DisplayName("重要度 ≥4 升档 focus（特殊型常驻焦点；升档计算在 refreshProject，tierOf 读缓存）")
    void importancePromotesToFocus() {
        when(npcDiagnosticsPort.charactersOfProject(1L))
                .thenReturn(List.of(ch(5L, "common", "YOUTH", 4, null)));
        // 重要度 ≥4 在升档判定第一步短路，不触碰事件/关系读面；refreshProject 已建档位缓存，tierOf 不再查角色行
        List<String> promotions = service.refreshProject(1L, 1_000_000L);
        assertTrue(promotions.contains("npc:5"), "重要度 4 的普通居民也升档进清单");
        assertEquals(BrainTierService.TIER_FOCUS, service.tierOf(1L, "npc:5"), "刷新后读缓存即 focus");
        verify(npcDiagnosticsPort, never()).characterOf(5L);
    }

    @Test
    @DisplayName("refreshProject：档位持久化 + 升档清单返回")
    void refreshProjectPersistsAndReturnsPromotions() {
        when(npcDiagnosticsPort.charactersOfProject(1L))
                .thenReturn(List.of(ch(6L, "common", "YOUTH", 2, null, BrainTierService.TIER_AMBIENT),
                        ch(7L, "common", "YOUTH", 5, null, BrainTierService.TIER_AMBIENT)));
        // 重要度 5 短路升档；重要度 2 的 common 判定时事件/关系读面返回空（走完 ②③④ 判定）
        when(eventRepository.query(eq(1L), any(com.holzyn.actor.shared.dto.world.WorldEventQuery.class)))
                .thenReturn(List.of());
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
        List<String> promotions = service.refreshProject(1L, 1_000_000L);
        assertTrue(promotions.contains("npc:7"), "重要度 5 → 升档进清单");
        verify(characterCommandPort).applyBrainTier(7L, BrainTierService.TIER_FOCUS);
        // 重要度 2 算出 ambient 且原值就是 ambient → 不写库（防每 tick 写放大）
        verify(characterCommandPort, never()).applyBrainTier(6L, BrainTierService.TIER_AMBIENT);
    }

    // ==================== N5 注意力语义通道 ====================

    /** 普通 NPC 无任何规则升档条件的判定环境（事件/关系读面空）。 */
    private void stubNoRulePromotion(NpcDiagnosticView c) {
        when(npcDiagnosticsPort.charactersOfProject(1L)).thenReturn(List.of(c));
        when(eventRepository.query(eq(1L), any(com.holzyn.actor.shared.dto.world.WorldEventQuery.class)))
                .thenReturn(List.of());
        when(characterQueryPort.relationsOfProject(1L)).thenReturn(List.of());
    }

    @Test
    @DisplayName("N5 applyAttention：注意力高（level=3）→ 语义升档 focus（保持窗口内）")
    void applyAttentionHighPromotes() {
        NpcDiagnosticView common = ch(8L, "common", "YOUTH", 2, 99, BrainTierService.TIER_AMBIENT);
        when(npcDiagnosticsPort.characterOf(8L)).thenReturn(common);
        stubNoRulePromotion(common);
        service.applyAttention(1L, "npc:8", 3, 1_000_000L);
        assertEquals(BrainTierService.TIER_FOCUS, service.tierOf(1L, "npc:8"), "注意力高 → 语义升档 focus");
        verify(characterCommandPort).applyBrainTier(8L, BrainTierService.TIER_FOCUS);
    }

    @Test
    @DisplayName("N5 applyAttention：注意力低（level≤1，普通 NPC）→ 语义降档 ambient（升档痕迹在场）")
    void applyAttentionLowDemotes() {
        NpcDiagnosticView common = ch(9L, "common", "YOUTH", 2, 99, BrainTierService.TIER_AMBIENT);
        // 第一次读到 ambient，写入 focus 之后生产上会重新读到 focus（端口不再回写夹具）——
        // 用两个返回值模拟这次重读，否则第二次的 previous 仍是 ambient，判定「没变化」不写库
        when(npcDiagnosticsPort.characterOf(9L))
                .thenReturn(common, ch(9L, "common", "YOUTH", 2, 99, BrainTierService.TIER_FOCUS));
        stubNoRulePromotion(common);
        // 先高注意力升档（语义 focus），再低注意力 → 语义降档 ambient
        service.applyAttention(1L, "npc:9", 3, 2_000_000L);
        service.applyAttention(1L, "npc:9", 1, 2_000_300L);
        assertEquals(BrainTierService.TIER_AMBIENT, service.tierOf(1L, "npc:9"),
                "注意力低且普通 NPC → 语义降档回 ambient");
        verify(characterCommandPort).applyBrainTier(9L, BrainTierService.TIER_FOCUS);
        verify(characterCommandPort).applyBrainTier(9L, BrainTierService.TIER_AMBIENT);
    }

    @Test
    @DisplayName("N5 applyAttention：中性（level=2）→ 清语义痕迹回默认档")
    void applyAttentionNeutralClears() {
        NpcDiagnosticView common = ch(10L, "common", "YOUTH", 2, 99, BrainTierService.TIER_AMBIENT);
        when(npcDiagnosticsPort.characterOf(10L)).thenReturn(common);
        stubNoRulePromotion(common);
        service.applyAttention(1L, "npc:10", 3, 3_000_000L);
        assertEquals(BrainTierService.TIER_FOCUS, service.tierOf(1L, "npc:10"));
        service.applyAttention(1L, "npc:10", 2, 3_000_300L);
        assertEquals(BrainTierService.TIER_AMBIENT, service.tierOf(1L, "npc:10"),
                "中性注意力清语义痕迹 → 回默认档 ambient");
    }

    @Test
    @DisplayName("N5 applyAttention：语义通道配置关闭 → 零副作用（规则硬基线不受影响）")
    void applyAttentionSemanticDisabled() {
        properties.getLod().setSemanticEnabled(false);
        NpcDiagnosticView common = ch(11L, "common", "YOUTH", 2, null, BrainTierService.TIER_AMBIENT);
        when(npcDiagnosticsPort.characterOf(11L)).thenReturn(common);
        service.applyAttention(1L, "npc:11", 3, 4_000_000L);
        assertEquals(BrainTierService.TIER_AMBIENT, service.tierOf(1L, "npc:11"),
                "semantic-enabled=false → 注意力语义通道零副作用");
    }
}
