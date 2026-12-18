package com.holzyn.actor.domain.agent.perception;

import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.map.MapMovementView;
import com.holzyn.actor.shared.dto.map.MapPathView;
import com.holzyn.actor.shared.dto.map.MapPlaceView;
import com.holzyn.actor.shared.dto.map.SpatialFixView;
import com.holzyn.actor.shared.port.map.MovementPort;
import com.holzyn.actor.shared.port.map.SpatialQueryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The spatial section and the spatial constraint section, the guardrails added after the incident in a real run on

 *
 * What they guard against: a real run produced "walking on the road to the river temple, starting from the blacksmith's
 * shop", where the coordinates came from the authority row, in metres on the map, while the description of the path in
 * progress read the sandbox movement row with its own 0 to 500 coordinates. The heading and the starting point therefore
 * came from two different datasets, and the model followed the sentence. The other guardrail is the spatial constraint
 * section: the environment reached the prompt without changing decisions, with a total variation distance of 2.4 to 9.6
 * percent in counterfactual experiments, because it was narration rather than a rule.
 *
 * changed the approach. This class used to inject the four read services of map directly and assemble entities,
 * namely NpcSpatialView, five repositories and ActorNpcPath with ActorMovement. After perception only knows contracts,
 * so the class now mocks SpatialQueryPort and MovementPort and constructs contract values directly. The assertions
 * changed from which entity a repository returns to which fact a port provides, which means every expectation below
 * depends only on contract fields and never on how map stores things internally.
 */
class PerceptionSpatialSegmentTest {

    private ActorCharacterRepository characterRepository;
    private SpatialQueryPort spatialPort;
    private MovementPort movementPort;
    private PerceptionService service;

    @BeforeEach
    void setUp() {
        characterRepository = mock(ActorCharacterRepository.class);
        spatialPort = mock(SpatialQueryPort.class);
        movementPort = mock(MovementPort.class);
        service = new PerceptionService(
                com.holzyn.actor.testsupport.ViewFixtures.queryPort(characterRepository,
                        mock(ActorCharacterRelationRepository.class)),
                mock(WorldClockService.class), mock(WorldEventBus.class));
        ReflectionTestUtils.setField(service, "npcSpatialView", spatialPort);
        ReflectionTestUtils.setField(service, "movementService", movementPort);
        // the livelihood attributes go through the P104 port, with the real adapter so that the rules match
        // production.
        ReflectionTestUtils.setField(service, "provisionQueryPort",
                new com.holzyn.actor.domain.item.plugin.ProvisionQueryPortAdapter());
        // The candidates and nearby others default to empty, because these assertions only care that the path
        // description and the coordinates share one source.
        when(spatialPort.candidates(anyLong(), anyDouble(), anyDouble(), anyInt())).thenReturn(List.of());
        when(spatialPort.nearbyAuthority(anyLong(), anyDouble(), anyDouble(),
                anyString(), anyDouble(), anyInt())).thenReturn(List.of());
    }

    /** Authority-side coordinates in metres, marked source authority, which tells perception which coordinate set to look things up in. */
    private SpatialFixView authorityFix(String featureCode) {
        return new SpatialFixView("npc:5", null, 543.0, 636.0, 0d, featureCode, 1000L, 1000L,
                "static", null, false, SpatialFixView.SOURCE_AUTHORITY);
    }

    /** The authority-side path in progress, holding metre coordinates, the departure and arrival instants and the polyline points. */
    private MapPathView path(String toRef, String pointsJson) {
        return new MapPathView(1L, 1L, 1L, "npc:5", pointsJson, null, 1000L, 1660L,
                null, toRef, MovementPort.REASON_PLAN, "walking", 0);
    }

    /** The sandbox movement row in grid units, holding only the target name and the endpoints, which perception reads only when the coordinates come from the sandbox. */
    private MapMovementView sandboxMove(String targetName) {
        return new MapMovementView(1L, 1L, "npc:5", 0d, 0d, 10d, 10d, 900L, 1600L, 0.05,
                MapMovementView.STATUS_WALKING, MovementPort.REASON_DECISION, null, targetName);
    }

    /** The location view with the four checks the constraint section reads: recognisable, indoors, occupied and whether it is my own home. */
    private MapPlaceView place(String featureCode, String name, String category,
                               boolean hasHome, boolean mine) {
        return new MapPlaceView(featureCode, name, category, false, hasHome, mine);
    }

    // ==================== A path description must share the source of the coordinates ====================

    /**
     * When the coordinates come from the authority row, the phrase about where the character is walking may only read
     * the authority-side path; the target of the sandbox movement row must never appear in the sentence.
     */
    @Test
    void authorityInTransitReadsAuthorityPathNotSandboxMovement() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_blacksmith_19")));
        when(spatialPort.featureName(1L, "f_blacksmith_19")).thenReturn("铁匠铺");
        when(spatialPort.walkingPathOf(1L, "npc:5")).thenReturn(Optional.of(path("loc:河神庙", null)));
        when(movementPort.inTransitMove(1L, "npc:5")).thenReturn(sandboxMove("阿珍家"));

        String text = (String) ReflectionTestUtils.invokeMethod(service, "spatialSegment", 1L, "npc:5", 1000L);

        assertThat(text).isNotNull();
        assertThat(text).contains("正走在去河神庙的路上");
        assertThat(text).contains("从铁匠铺出发");
        assertThat(text).doesNotContain("阿珍家");
    }

    /**
     * When the authority row has no path in progress the text must not claim the character is walking; if the character
     * is standing still, the text says where it is.
     */
    @Test
    void authorityWithoutPathFallsBackToResidence() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_blacksmith_19")));
        when(spatialPort.featureName(1L, "f_blacksmith_19")).thenReturn("铁匠铺");
        when(spatialPort.walkingPathOf(1L, "npc:5")).thenReturn(Optional.empty());
        when(movementPort.inTransitMove(1L, "npc:5")).thenReturn(sandboxMove("阿珍家"));

        String text = (String) ReflectionTestUtils.invokeMethod(service, "spatialSegment", 1L, "npc:5", 1000L);

        assertThat(text).contains("在铁匠铺");
        assertThat(text).doesNotContain("正走在去");
        assertThat(text).doesNotContain("阿珍家");
    }

    /**
     * The path row still says walking while the character has been placed elsewhere, geometrically more than 20 metres
     * off the path, so the text must no longer claim the character is walking.
     */
    @Test
    void stalePathIgnoredWhenPositionOffRoute() {
        SpatialFixView fix = new SpatialFixView("npc:5", null, 900.0, 900.0, 0d, "f_home_62", 1000L, 1000L,
                "static", null, false, SpatialFixView.SOURCE_AUTHORITY);
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(fix));
        when(spatialPort.featureName(1L, "f_home_62")).thenReturn("阿珍家");
        when(spatialPort.walkingPathOf(1L, "npc:5"))
                .thenReturn(Optional.of(path("loc:河神庙", "[[532.11,638.3],[452.14,266.44]]")));

        String text = (String) ReflectionTestUtils.invokeMethod(service, "spatialSegment", 1L, "npc:5", 1000L);

        assertThat(text).contains("在阿珍家");
        assertThat(text).doesNotContain("正走在去");
    }

    // ==================== Spatial constraints: the environment turns from narration into a rule ====================

    /** Somebody else's home must produce actionable constraints, such as "this is not your home, knock before entering". */
    @Test
    void spatialConstraintWarnsWhenAtOthersHome() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_home_62")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("f_home_62", "阿珍家", "民居", true, false));

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).startsWith("【Space limits】你在阿珍家");
        assertThat(text).contains("不是你家");
        assertThat(text).contains("敲门");
        // the text also gained criteria for what may and may not be done, because the scoring model only
        // consumes those.
        assertThat(text).contains("【Space options】");
        assertThat(text).contains("不可做：自己推门进去");
    }

    /** At home the same sentence about going in to fetch a chisel is legitimate, so the constraint must say the character may come and go freely. */
    @Test
    void spatialConstraintAllowsOwnHome() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_home_5")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("f_home_5", "老吴家", "民居", true, true));

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).contains("自己的住处");
        assertThat(text).contains("自由进出");
        assertThat(text).contains("【Space options】");
        assertThat(text).contains("可做：自由进出");
        assertThat(text).doesNotContain("自己推门进去");
    }

    /** An unfamiliar place with missing elements degrades to a single line saying the character should first work out whose land this is, and must never return a half sentence. */
    @Test
    void spatialConstraintDegradesWhenFeatureMissing() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_unknown")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("", "", null, false, false));
        when(spatialPort.featureName(1L, "f_unknown")).thenReturn(null);

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).startsWith("【Space limits】");
        assertThat(text).contains("再动手");
    }

    /** Without coordinates there is no constraint section, so nothing is guessed or invented. */
    @Test
    void spatialConstraintEmptyWhenNoPosition() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.empty());
        assertThat(service.spatialConstraint(1L, "npc:5", 1000L)).isEmpty();
    }

    /**
     * At the market the list of what may be done must include buying and selling.
     *
     * In the whole-world long run, a character standing at the market read a list holding only staying, talking,
     * watching and resting, and of 432 decisions just one mentioned buying, with zero completed trades. The option
     * sentence is the only criterion the model can check against, and without it the I2 market does not exist in the
     * real world.
     */
    @Test
    void spatialConstraintOffersTradeAtShop() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_market")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("f_market", "集市", "公共", false, false));

        com.holzyn.actor.shared.dto.world.WorldLocationView loc = new com.holzyn.actor.shared.dto.world.WorldLocationView(
                8L, "集市", "outdoor", null, null, null, null, null, null, null);
        com.holzyn.actor.shared.port.world.LocationQueryPort locationRepository =
                mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(loc));
        ReflectionTestUtils.setField(service, "locationQueryPort", locationRepository);

        com.holzyn.actor.shared.port.item.InventoryPort port =
                mock(com.holzyn.actor.shared.port.item.InventoryPort.class);
        when(port.list(1L, "loc:8")).thenReturn(List.of(
                new com.holzyn.actor.shared.dto.item.ItemView("面包", "面包", "food", 10, 100, null, null)));
        ReflectionTestUtils.setField(service, "inventoryPort", port);
        com.holzyn.actor.shared.port.item.ItemPolicyPort itemPolicy =
                mock(com.holzyn.actor.shared.port.item.ItemPolicyPort.class);
        when(itemPolicy.itemEnabled()).thenReturn(true);
        ReflectionTestUtils.setField(service, "itemPolicyPort", itemPolicy);

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).contains("可做：问价、买东西");
        assertThat(text).contains("柜台上有货");
        assertThat(text).contains("不可做：自己进后堂取货");
    }

    /** In the home yard the list must mention going to the market to buy what is missing, so a character at home still thinks of shopping. */
    @Test
    void spatialConstraintPointsToMarketFromHome() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_home_5")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("f_home_5", "老吴家", "民居", true, true));

        com.holzyn.actor.shared.dto.world.WorldLocationView shop = new com.holzyn.actor.shared.dto.world.WorldLocationView(
                8L, "集市", "outdoor", null, null, null, null, null, null, null);
        com.holzyn.actor.shared.port.world.LocationQueryPort locationRepository =
                mock(com.holzyn.actor.shared.port.world.LocationQueryPort.class);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(shop));
        ReflectionTestUtils.setField(service, "locationQueryPort", locationRepository);

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).contains("可做：自由进出");
        assertThat(text).contains("去「集市」买");
    }

    // ==================== The player avatar must appear in what an NPC sees ====================

    /**
     * When the player and the character stand in the same place, the description of staying there must say that the
     * player is here too.
     *
     * This case has to exist because, if what an NPC sees lists other characters but not the user, the character will
     * talk in front of the player about nobody having come today. That is not an immersion problem; the fact is simply
     * wrong.
     */
    @Test
    void playerPresenceAppearsWhenAtSamePlace() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_blacksmith_19")));
        when(spatialPort.featureName(1L, "f_blacksmith_19")).thenReturn("铁匠铺");
        when(spatialPort.walkingPathOf(1L, "npc:5")).thenReturn(Optional.empty());
        com.holzyn.actor.shared.port.character.PlayerAvatarPort avatarPort =
                mock(com.holzyn.actor.shared.port.character.PlayerAvatarPort.class);
        when(avatarPort.presentOf(1L)).thenReturn(Optional.of(new com.holzyn.actor.shared.dto.character.AvatarView(
                1L, "阿禾", null, "铁匠铺", 543.0, 636.0, 1000L, List.of())));
        ReflectionTestUtils.setField(service, "playerAvatarPort", avatarPort);

        String text = (String) ReflectionTestUtils.invokeMethod(service, "spatialSegment", 1L, "npc:5", 1000L);

        assertThat(text).contains("在铁匠铺");
        assertThat(text).contains("阿禾也在这里");
    }

    /** When the player is elsewhere, or has not entered the world, the description must not invent an extra person. */
    @Test
    void playerPresenceAbsentWhenAtOtherPlace() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_blacksmith_19")));
        when(spatialPort.featureName(1L, "f_blacksmith_19")).thenReturn("铁匠铺");
        when(spatialPort.walkingPathOf(1L, "npc:5")).thenReturn(Optional.empty());
        com.holzyn.actor.shared.port.character.PlayerAvatarPort avatarPort =
                mock(com.holzyn.actor.shared.port.character.PlayerAvatarPort.class);
        when(avatarPort.presentOf(1L)).thenReturn(Optional.of(new com.holzyn.actor.shared.dto.character.AvatarView(
                1L, "阿禾", null, "河神庙", 120.0, 80.0, 1000L, List.of())));
        ReflectionTestUtils.setField(service, "playerAvatarPort", avatarPort);

        String text = (String) ReflectionTestUtils.invokeMethod(service, "spatialSegment", 1L, "npc:5", 1000L);

        assertThat(text).contains("在铁匠铺");
        assertThat(text).doesNotContain("也在这里");
    }

}
