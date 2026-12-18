package com.holzyn.actor.domain.growth.legacy;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.growth.config.GrowthProperties;
import com.holzyn.actor.domain.growth.lineage.LineageService;
import com.holzyn.actor.domain.growth.milestone.GrowthMilestoneRepository;
import com.holzyn.actor.domain.growth.persona.PersonaDims;
import com.holzyn.actor.domain.growth.persona.PersonaProfile;
import com.holzyn.actor.domain.growth.persona.service.PersonaService;
import com.holzyn.actor.shared.dto.character.NpcDiagnosticView;
import com.holzyn.actor.shared.port.character.NpcDiagnosticsPort;
import com.holzyn.actor.testsupport.ViewFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests of the legacy transfer that follows a death, for O6 G4 and Q8, covering text-level inheritance, the
 * inheritance order and the fallback to communal clan property.
 *
 * The growth round of change 148 narrowed the entry signature to a reference plus a moment, as 
 * transferOnDeath(projectId, npcRef, gameSecond), and the service now fetches the projection of the deceased itself by
 * that reference. A test therefore only states who died instead of assembling an entity as an argument.
 */
@ExtendWith(MockitoExtension.class)
class LegacyServiceTest {

    @Mock private NpcDiagnosticsPort npcDiagnosticsPort;
    @Mock private LineageService lineageService;
    @Mock private PersonaService personaService;
    @Mock private GrowthMilestoneRepository milestoneRepository;
    @Mock private AgentMemoryService agentMemoryService;
    @Mock private WorldEventPublishPort worldEventBus;
    @Mock private IdentityPort currentUserProvider;

    private LegacyService service;
    private NpcDiagnosticView deceased;

    @BeforeEach
    void setUp() {
        GrowthProperties props = new GrowthProperties();
        service = new LegacyService(npcDiagnosticsPort, lineageService, personaService, milestoneRepository,
                ViewFixtures.memoryPort(agentMemoryService), worldEventBus, currentUserProvider, props);
        deceased = ch(1L, "沈老族长", "男", "ELDER");
        lenient().when(npcDiagnosticsPort.characterOf(1L)).thenReturn(deceased);
        // The profile of the deceased carries property
        PersonaProfile p = PersonaProfile.empty(1L, 1L);
        PersonaDims.Identity identity = new PersonaDims.Identity();
        PersonaDims.Property prop = new PersonaDims.Property();
        prop.setHouse("祖宅一座");
        prop.setLandMu(32.0);
        prop.setHeirlooms(List.of("传家印信"));
        identity.setProperty(prop);
        p.getDims().setIdentity(identity);
        lenient().when(personaService.profileOf(1L)).thenReturn(p);
        lenient().when(milestoneRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private NpcDiagnosticView ch(Long id, String name, String gender, String stage) {
        return new NpcDiagnosticView(id, 1L, name, "special", null, null, null, gender,
                null, null, null, null, 30, null, stage, null, null, null, null, null,
                null, null, null, null, null, null, null);
    }

    @Test
    @DisplayName("Q8：配偶在世 → 遗产转配偶（档案 property 追加 + 记忆 + 里程碑）")
    void transferToSpouse() {
        NpcDiagnosticView spouse = ch(2L, "柳氏", "女", "MIDDLE");
        when(lineageService.spouseOf(1L, "npc:1")).thenReturn(Optional.of("npc:2"));
        when(lineageService.alive(1L, "npc:2")).thenReturn(true);
        when(npcDiagnosticsPort.characterOf(2L)).thenReturn(spouse);
        // The heir profile is empty, since appendLegacyToHeir goes through profileOrEmpty
        when(personaService.profileOrEmpty(2L)).thenReturn(PersonaProfile.empty(1L, 2L));
        service.transferOnDeath(1L, "npc:1", 1000L);
        verify(agentMemoryService).recordObservation(anyLong(), anyString(), anyString(), any());
        // The heir profile is written back, so savePersona is called
        verify(personaService).savePersona(anyLong(), any(PersonaProfile.class), anyString());
    }

    @Test
    @DisplayName("Q8：配偶已故 → 长子/长女继承（谱系 childrenOf 顺序）")
    void transferToEldestChild() {
        when(lineageService.spouseOf(1L, "npc:1")).thenReturn(Optional.of("npc:2"));
        when(lineageService.alive(1L, "npc:2")).thenReturn(false);
        NpcDiagnosticView child = ch(3L, "沈砚舟", "男", "PRIME");
        when(lineageService.childrenOf(1L, "npc:1")).thenReturn(List.of("npc:3", "npc:4"));
        when(lineageService.alive(1L, "npc:3")).thenReturn(true);
        when(npcDiagnosticsPort.characterOf(3L)).thenReturn(child);
        when(personaService.profileOrEmpty(3L)).thenReturn(PersonaProfile.empty(1L, 3L));
        service.transferOnDeath(1L, "npc:1", 1000L);
        verify(personaService).savePersona(anyLong(), any(PersonaProfile.class), anyString());
    }

    @Test
    @DisplayName("Q8：无在世血亲 → 族中公产（不落个人，事件留痕）")
    void transferToClanWhenNoHeir() {
        when(lineageService.spouseOf(1L, "npc:1")).thenReturn(Optional.empty());
        when(lineageService.childrenOf(1L, "npc:1")).thenReturn(List.of());
        when(lineageService.parentEdgesOf(1L, "npc:1")).thenReturn(List.of());
        service.transferOnDeath(1L, "npc:1", 1000L);
        verify(personaService, never()).savePersona(anyLong(), any(PersonaProfile.class), anyString());
        verify(worldEventBus).publish(anyLong(), anyLong(), any());
    }

    @Test
    @DisplayName("Q8：亡者无财产 → 零动作（零阻断）")
    void noPropertyNoTransfer() {
        PersonaProfile empty = PersonaProfile.empty(1L, 1L);
        when(personaService.profileOf(1L)).thenReturn(empty);
        service.transferOnDeath(1L, "npc:1", 1000L);
        verify(worldEventBus, never()).publish(anyLong(), anyLong(), any());
        verify(personaService, never()).savePersona(anyLong(), any(PersonaProfile.class), anyString());
    }

    @Test
    @DisplayName("Q8：遗产文本提取正确（房/田/粮/钱/传家物拼装并写入受让人档案）")
    void propertyTextAssembled() {
        NpcDiagnosticView ch = ch(9L, "铺面主", "男", "PRIME");
        when(npcDiagnosticsPort.characterOf(9L)).thenReturn(ch);
        PersonaProfile p = PersonaProfile.empty(1L, 9L);
        PersonaDims.Identity identity = new PersonaDims.Identity();
        PersonaDims.Property prop = new PersonaDims.Property();
        prop.setHouse("铺面一间");
        prop.setMoneyGuan(12.0);
        identity.setProperty(prop);
        p.getDims().setIdentity(identity);
        when(personaService.profileOf(9L)).thenReturn(p);
        when(lineageService.spouseOf(1L, "npc:9")).thenReturn(Optional.of("npc:8"));
        when(lineageService.alive(1L, "npc:8")).thenReturn(true);
        NpcDiagnosticView heir = ch(8L, "继承人", "女", "PRIME");
        when(npcDiagnosticsPort.characterOf(8L)).thenReturn(heir);
        when(personaService.profileOrEmpty(8L)).thenReturn(PersonaProfile.empty(1L, 8L));
        service.transferOnDeath(1L, "npc:9", 1000L);
        // Capture the profile handed to savePersona and assert that the legacy text lands in property.heirlooms
        org.mockito.ArgumentCaptor<PersonaProfile> captor =
                org.mockito.ArgumentCaptor.forClass(PersonaProfile.class);
        verify(personaService).savePersona(org.mockito.ArgumentMatchers.eq(8L), captor.capture(),
                org.mockito.ArgumentMatchers.eq("inheritance"));
        PersonaProfile saved = captor.getValue();
        assertNotNull(saved.getDims().getIdentity().getProperty());
        assertTrue(saved.getDims().getIdentity().getProperty().getHeirlooms().stream()
                .anyMatch(h -> h.contains("铺面一间")), "受让人档案应含遗产条目：" + saved.getDims().getIdentity().getProperty().getHeirlooms());
    }
}
