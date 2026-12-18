package com.holzyn.actor.domain.agent.runtime;

import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.npc.profile.entity.ActorCharacter;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.shared.dto.world.WorldFrameSnapshot;
import com.holzyn.actor.shared.port.world.WorldFramePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Regression tests for keeping deceased characters, those in the DECEASED stage, out of world execution, from the
 * long-run fix of.
 *
 * Background: the long run proved the problem. After Lei Dazhuang, npc:6, was badly hurt in a bandit raid on the village
 * and died, the hourly decision, the real-time decision, the environmental stimulus and the solitude checks kept
 * scheduling him, because the scheduling lists filtered only on deleted and never on the DECEASED stage. The result was
 * absurd actions such as a dead man cooking porridge, which hit three of four Judge samples and dropped the score from
 * 40.7 to 16.0, and it wasted AI budget. The fix is the unified ActorCharacter.isDeceased() check plus filtering on every
 * scheduling entry list.
 *
 * This class guards the entity semantics, the exclusion of the deceased from environmental stimulus targets, and the rule
 * that a deceased character does not block somebody else from being alone.
 */
class DeceasedDispatchGuardTest {

    private ActorCharacterRepository characterRepository;
    private RealtimeDecisionProperties props;
    private SolitudeService solitudeService;
    private RealTimeDecisionService realTimeDecisionService;
    private EnvironmentStimulusService envService;

    @BeforeEach
    void setUp() {
        characterRepository = Mockito.mock(ActorCharacterRepository.class);
        props = new RealtimeDecisionProperties();
        // the scheduling entry points read characters only through CharacterQueryPort, with the real adapter
        // wrapping the mock repository.
        solitudeService = new SolitudeService(
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null), props);
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(any(), any())).thenReturn(List.of());

        WorldEventBus worldEventBus = Mockito.mock(WorldEventBus.class);
        realTimeDecisionService = Mockito.mock(RealTimeDecisionService.class);
        WorldFramePort worldFramePort = Mockito.mock(WorldFramePort.class);
        BudgetGuard budgetGuard = Mockito.mock(BudgetGuard.class);
        when(budgetGuard.tryConsume(any())).thenReturn(true);
        envService = new EnvironmentStimulusService(props, worldEventBus, realTimeDecisionService,
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository, null),
                worldFramePort, budgetGuard);
    }

    // ==================== Entity semantics ====================

    @Test
    void isDeceased_stageBased() {
        ActorCharacter dead = new ActorCharacter();
        dead.setStage("DECEASED");
        assertTrue(dead.isDeceased(), "stage=DECEASED → 已故");

        ActorCharacter alive = new ActorCharacter();
        alive.setStage("PRIME");
        assertFalse(alive.isDeceased(), "stage=PRIME → 在世");

        ActorCharacter noStage = new ActorCharacter();
        assertFalse(noStage.isDeceased(), "stage=null → 在世（保守不拦）");
    }

    // ==================== Environmental stimulus targets exclude the deceased ====================

    private ActorCharacter newChar(Long id, String name, String location, String stage) {
        ActorCharacter c = new ActorCharacter();
        c.setId(id);
        c.setName(name);
        c.setLocation(location);
        c.setProjectId(1L);
        c.setDeleted(0);
        c.setStage(stage);
        return c;
    }

    private static WorldFrameSnapshot weatherFrame(Map<String, WorldFrameSnapshot.WeatherEntry> weather) {
        return new WorldFrameSnapshot(1L, weather, List.of(), List.of(), List.of(), null, new ArrayList<>());
    }

    @Test
    void onFrameChanged_globalWeatherExcludesDeceased() {
        // The deceased character npc:2 and the living character npc:1 share the area, and only the living one should
        // receive the environmental stimulus.
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(
                        newChar(1L, "甲", "集市", "PRIME"),
                        newChar(2L, "乙（已故）", "村口牌坊", "DECEASED")));
        Map<String, WorldFrameSnapshot.WeatherEntry> prevW = new LinkedHashMap<>();
        prevW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("晴", 15d, null));
        Map<String, WorldFrameSnapshot.WeatherEntry> currW = new LinkedHashMap<>();
        currW.put("青禾村", new WorldFrameSnapshot.WeatherEntry("暴雨", 15d, null));
        envService.onFrameChanged(1L, weatherFrame(prevW), weatherFrame(currW), 100000L);
        verify(realTimeDecisionService).onStimulus(eq(1L), eq("npc:1"),
                eq(StimulusType.ENVIRONMENT), anyString(), eq(100000L));
        verify(realTimeDecisionService, never()).onStimulus(eq(1L), eq("npc:2"),
                eq(StimulusType.ENVIRONMENT), anyString(), any());
    }

    // ==================== The solitude check excludes the deceased ====================

    @Test
    void isAlone_deceasedOtherAtSameLocationDoesNotBlock() {
        // The deceased character shares the location, yet it must not block the solitude result, because the dead do not
        // count as present.
        ActorCharacter me = new ActorCharacter();
        me.setId(1L);
        me.setLocation("茶馆");
        me.setDeleted(0);
        me.setStage("PRIME");
        ActorCharacter dead = new ActorCharacter();
        dead.setId(2L);
        dead.setLocation("茶馆");
        dead.setDeleted(0);
        dead.setStage("DECEASED");
        when(characterRepository.findByProjectIdAndDeletedOrderByIdAsc(eq(1L), eq(0)))
                .thenReturn(List.of(me, dead));
        assertTrue(solitudeService.isAlone(1L, "npc:1"),
                "同地点仅有已故角色 → 仍视为独处（修复后行为）");
    }
}
