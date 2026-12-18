package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.config.WorldInfoProperties;
import com.holzyn.actor.domain.world.entity.ActorInfoDiffusion;
import com.holzyn.actor.domain.world.entity.ActorInfoPacket;
import com.holzyn.actor.domain.world.entity.ActorWorldFrame;
import com.holzyn.actor.domain.world.entity.ActorWorldLocation;
import com.holzyn.actor.domain.world.repository.ActorInfoDiffusionRepository;
import com.holzyn.actor.domain.world.repository.ActorInfoPacketRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldFrameRepository;
import com.holzyn.actor.domain.world.repository.WorldLocationRepository;
import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.dto.map.SandboxNpcPosition;
import com.holzyn.actor.shared.dto.world.WorldEventCommand;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.shared.port.map.SandboxQueryPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.world.service.InfoDiffusionService;

/**
 * Unit tests for the information packet diffusion engine, part of the world evolution and game time system 
 * domain/world/service.
 *
 * Verifies the static pure logic, namely the arrival time formula, Euclidean distance, propagation node rotation and
 * mile formatting; the hourly diffusion, where the origin arrives at once, near regions arrive after a distance based
 * delay, far regions are not reached yet and the materialized row carries its fields; the stop on expiry, where an
 * expired packet stops diffusing; one arrival event per packet and region on first arrival, which is idempotent
 * de-duplication; zero diffusion while the switch is off; and the filters of the read endpoint by region, expired flag
 * and packet id.
 */
class InfoDiffusionServiceTest {

    private ActorInfoPacketRepository packetRepository;
    private ActorInfoDiffusionRepository diffusionRepository;
    private ActorWorldFrameRepository frameRepository;
    private WorldLocationRepository locationRepository;
    private CharacterQueryPort characterQueryPort;
    private SandboxQueryPort sandboxQueryPort;
    private WorldEventPublishPort worldEventPublishPort;
    private InfoDistortionService distortionService;
    private WorldInfoProperties props;
    private InfoDiffusionService service;

    /** Snapshots of the diffusion rows that were saved */
    private final List<ActorInfoDiffusion> savedRows = new ArrayList<>();
    /** Snapshots of the events that were published */
    private final List<WorldEventCommand> published = new ArrayList<>();

    @BeforeEach
    void setUp() {
        packetRepository = Mockito.mock(ActorInfoPacketRepository.class);
        diffusionRepository = Mockito.mock(ActorInfoDiffusionRepository.class);
        frameRepository = Mockito.mock(ActorWorldFrameRepository.class);
        locationRepository = Mockito.mock(WorldLocationRepository.class);
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        sandboxQueryPort = Mockito.mock(SandboxQueryPort.class);
        worldEventPublishPort = Mockito.mock(WorldEventPublishPort.class);
        distortionService = Mockito.mock(InfoDistortionService.class);
        props = new WorldInfoProperties();
        service = new InfoDiffusionService(packetRepository, diffusionRepository, frameRepository,
                locationRepository, sandboxQueryPort, characterQueryPort, worldEventPublishPort,
                distortionService, props, new ObjectMapper(),
                Mockito.mock(com.holzyn.actor.shared.port.world.WorldSettingPort.class));
        // Part of the P0 fix: arrival events now publish asynchronously after the transaction commits.
        // This unit test has no transaction context and is not a Spring container, so delivery happens directly, and
        // injecting a same-thread executor makes publishing deterministically synchronous so the assertions below keep
        // their meaning. The real asynchronous and transactional boundary is covered by
        // InfoDiffusionServiceArrivalAsyncTest.
        service.setArrivalPublishExecutor(Runnable::run);

        when(diffusionRepository.findByPacketId(any())).thenReturn(List.of());
        when(diffusionRepository.findByProjectId(any())).thenReturn(List.of());
        when(packetRepository.findByProjectIdAndStatus(any(), any())).thenReturn(List.of());
        when(packetRepository.findByProjectId(any())).thenReturn(List.of());
        when(locationRepository.findByProjectId(any())).thenReturn(List.of());
        when(characterQueryPort.profilesOfProject(anyLong())).thenReturn(List.of());
        when(characterQueryPort.profilesOfProjectIncludingDeleted(anyLong())).thenReturn(List.of());
        when(sandboxQueryPort.npcPositionsOf(anyLong())).thenReturn(List.of());
        when(frameRepository.findByProjectIdAndStatus(any(), any())).thenReturn(List.of());
        when(sandboxQueryPort.sceneSizeOf(anyLong())).thenReturn(0);

        Mockito.doAnswer(inv -> {
            ActorInfoDiffusion d = inv.getArgument(0);
            if (d.getId() == null) {
                d.setId(1000L + savedRows.size());
            }
            savedRows.add(d);
            return d;
        }).when(diffusionRepository).save(any(ActorInfoDiffusion.class));
        Mockito.doAnswer(inv -> {
            published.add(inv.getArgument(2));
            return null;
        }).when(worldEventPublishPort).publish(any(), anyLong(), any(WorldEventCommand.class));
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    // ==================== Static pure logic ====================

    @Test
    void arrivalSecond_math() {
        assertEquals(172800L, InfoDiffusionService.arrivalSecond(86400L, 1.0, 1.0),
                "1 天/公里 × 1 公里 = 1 天 = 86400 秒");
        assertEquals(129600L, InfoDiffusionService.arrivalSecond(86400L, 0.5, 1.0),
                "0.5 天/公里 × 1 公里 = 0.5 天");
        assertEquals(86400L, InfoDiffusionService.arrivalSecond(86400L, 1.0, 0.0),
                "origin 自身距离 0 → 帧生成时刻即到");
        assertEquals(259200L, InfoDiffusionService.arrivalSecond(86400L, -1.0, 2.0),
                "非法速度回退缺省 1 天/公里");
    }

    @Test
    void distanceKm_euclideanAndFallback() {
        assertEquals(0.5d, InfoDiffusionService.distanceKm(new double[]{0, 0}, new double[]{500, 0}, 1.0),
                0.0001, "500 单位=500 米=0.5 公里");
        assertEquals(1.0d, InfoDiffusionService.distanceKm(null, new double[]{1, 1}, 1.0),
                "坐标缺失回退兜底距离");
        assertEquals(0.7d, InfoDiffusionService.distanceKm(new double[]{0, 0}, null, 0.7));
        assertEquals(1.0d, InfoDiffusionService.distanceKm(null, null, 0), "非法兜底回退 1.0");
    }

    @Test
    void relayedBy_deterministic() {
        String a = InfoDiffusionService.relayedBy(1L, List.of("商队", "信使"), "集市");
        String b = InfoDiffusionService.relayedBy(1L, List.of("商队", "信使"), "集市");
        assertEquals(a, b, "同包同区域恒同节点");
        assertTrue(List.of("商队", "信使").contains(a));
        String tpl = InfoDiffusionService.relayedBy(1L, List.of(), "渡口");
        assertTrue(List.of("商队", "信使", "行脚商贩", "流民", "驿卒", "走方郎中").contains(tpl),
                "渠道为空走模板池");
    }

    @Test
    void formatLi_formatting() {
        assertEquals("right where it happened", InfoDiffusionService.formatLi(0.01));
        assertEquals("2.0 li", InfoDiffusionService.formatLi(1.0));
        assertEquals("20 li", InfoDiffusionService.formatLi(10.0));
    }

    // ==================== Hourly diffusion ====================

    /** Builds a three location project with NPC coordinates: the market at [0,0], the ferry at [500,0] and the mountain shrine at [5000,0]. */
    private void stubThreeLocations() {
        when(locationRepository.findByProjectId(1L)).thenReturn(List.of(
                location(1L, "集市"), location(2L, "渡口"), location(3L, "山神庙")));
        when(characterQueryPort.profilesOfProject(1L)).thenReturn(List.of(
                profile(1L, "集市"), profile(2L, "渡口"), profile(3L, "山神庙")));
        when(sandboxQueryPort.npcPositionsOf(1L)).thenReturn(List.of(
                position("npc:1", 0d, 0d), position("npc:2", 500d, 0d), position("npc:3", 5000d, 0d)));
        when(sandboxQueryPort.sceneSizeOf(1L)).thenReturn(500);
    }

    /** Builds a frame with id 1 on day 1 generated at second 86400, plus a packet from the market at one day per kilometre that stays valid until day 5. */
    private ActorInfoPacket stubFrameAndPacket() {
        ActorWorldFrame frame = new ActorWorldFrame();
        frame.setId(1L);
        frame.setProjectId(1L);
        frame.setGameDay(1L);
        frame.setStatus("active");
        frame.setGeneratedAtGameSecond(86400L);
        frame.setMacroEventsJson("[]");
        when(frameRepository.findByProjectIdAndStatus(1L, "active")).thenReturn(List.of(frame));
        when(frameRepository.findAllById(Set.of(1L))).thenReturn(List.of(frame));

        ActorInfoPacket packet = new ActorInfoPacket();
        packet.setId(1L);
        packet.setFrameId(1L);
        packet.setProjectId(1L);
        packet.setInfoId("I-1-001-1");
        packet.setOrigin("集市");
        packet.setContent("集市粮价飞涨，有人开始囤粮");
        packet.setReliability(0.8);
        packet.setSpreadChannelsJson("[\"商队\",\"信使\"]");
        packet.setSpreadSpeedDaysPerKm(1.0);
        packet.setValidUntilDay(5L);
        packet.setDistortionRulesJson("[\"距离越远越夸大\"]");
        packet.setStatus("active");
        when(packetRepository.findByProjectIdAndStatus(1L, "active")).thenReturn(List.of(packet));
        return packet;
    }

    @Test
    void diffuseProject_originReachedNearDelayedFarNot() {
        stubThreeLocations();
        stubFrameAndPacket();
        when(distortionService.distortForRegion(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("据说集市粮价飞涨，有人开始囤粮");

        // 第 1 日 00:10（帧生成后 600 秒）：集市（距离 0）应到达；渡口（0.5km×1 天/km=0.5 天）未达；
        // 山神庙（5km×1 天/km=5 天）未达
        service.diffuseProject(1L, 86400L + 600L);

        assertEquals(1, savedRows.size(), "仅 origin 区域到达");
        ActorInfoDiffusion row = savedRows.get(0);
        assertEquals("集市", row.getRegion());
        assertEquals(Long.valueOf(86400L), row.getReachedGameSecond(), "origin 到达=帧生成时刻");
        assertTrue(row.getRelayedBy() != null && !row.getRelayedBy().isBlank(), "传播节点非空");
        assertEquals(1, published.size(), "仅 origin 首达发 1 条到达事件");
        WorldEventCommand spec = published.get(0);
        assertEquals("world_frame", spec.kind());
        assertEquals("engine", spec.source());
        assertEquals("global", spec.visibility());
        assertEquals(1, spec.importance());
        assertEquals("据说集市粮价飞涨，有人开始囤粮", spec.title());
        assertEquals("diffusion:1:1:1:集市", spec.sourceKey());
        assertTrue(spec.content().contains("据说"), "到达事件内容=区域传闻版");
    }

    @Test
    void diffuseProject_nearRegionReachedAfterDelay() {
        stubThreeLocations();
        stubFrameAndPacket();
        when(distortionService.distortForRegion(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("渡口也听到了风声");

        // 第 2 日 12:00（86400+86400+43200）：集市+渡口（0.5 天延迟=43200 秒 → 到达 129600 ≤ 216000）到达，山神庙未达
        service.diffuseProject(1L, 216000L);

        assertEquals(2, savedRows.size(), "集市+渡口应到达");
        List<String> regions = savedRows.stream().map(ActorInfoDiffusion::getRegion).toList();
        assertTrue(regions.contains("集市") && regions.contains("渡口"), "双区域到达: " + regions);
        assertEquals(2, published.size(), "两个区域各 1 条到达事件");
    }

    @Test
    void diffuseProject_expiredPacketStopsSpreading() {
        stubThreeLocations();
        ActorInfoPacket packet = stubFrameAndPacket();
        packet.setValidUntilDay(0L); // 第 1 日即过期

        service.diffuseProject(1L, 86400L + 600L);

        assertEquals("expired", packet.getStatus(), "过期包应置 expired");
        verify(packetRepository).save(packet);
        assertEquals(0, savedRows.size(), "过期包不再新增扩散行");
        assertEquals(0, published.size(), "过期包不发布到达事件");
    }

    @Test
    void diffuseProject_idempotentPerRegionNoRepeatEvent() {
        stubThreeLocations();
        stubFrameAndPacket();
        // 集市已有扩散行 → 不重复物化/不重复发事件
        ActorInfoDiffusion existing = new ActorInfoDiffusion();
        existing.setId(9L);
        existing.setRegion("集市");
        existing.setReachedGameSecond(86400L);
        when(diffusionRepository.findByPacketId(1L)).thenReturn(List.of(existing));

        service.diffuseProject(1L, 86400L + 600L);

        assertEquals(0, savedRows.size(), "已到达区域不重复物化");
        assertEquals(0, published.size(), "已到达区域不重复发事件");
    }

    @Test
    void diffuseProject_originWithoutCoordsReachedAtFrameTime() {
        // ⚠️ 语义铁律：origin 自身距离恒为 0（帧生成时刻即到）——即使 origin 不在坐标表（无坐标）
        // 也不走兜底距离（冒烟抓修：origin=青禾村内 曾因无坐标走了 1 公里兜底 → 到达时间错误）
        stubThreeLocations();
        ActorInfoPacket packet = stubFrameAndPacket();
        packet.setOrigin("外村"); // 不在世界地点/坐标表内
        when(distortionService.distortForRegion(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("外村传来的消息");

        service.diffuseProject(1L, 86400L + 600L);

        assertEquals(1, savedRows.size(), "仅 origin 区域到达（其余走 1 公里兜底 → 1 天延迟未达）");
        assertEquals("外村", savedRows.get(0).getRegion());
        assertEquals(Long.valueOf(86400L), savedRows.get(0).getReachedGameSecond(),
                "origin 自身到达=帧生成时刻（不因无坐标走兜底距离）");
    }

    @Test
    void diffuseProject_disabledDoesNothing() {
        props.setDiffusionEnabled(false);
        stubThreeLocations();
        stubFrameAndPacket();

        service.diffuseProject(1L, 86400L + 600L);

        assertEquals(0, savedRows.size());
        assertEquals(0, published.size());
        verify(diffusionRepository, never()).save(any());
    }

    @Test
    void diffuseProject_arrivalEventDisabledStillMaterializes() {
        props.setArrivalEventEnabled(false);
        stubThreeLocations();
        stubFrameAndPacket();

        service.diffuseProject(1L, 86400L + 600L);

        assertEquals(1, savedRows.size(), "事件关不影响扩散物化");
        assertEquals(0, published.size(), "事件关不发布到达事件");
    }

    // ==================== 读接口 ====================

    @Test
    void queryPackets_filtersByRegionAndExpired() {
        ActorInfoPacket active = new ActorInfoPacket();
        active.setId(1L);
        active.setOrigin("集市");
        active.setStatus("active");
        ActorInfoPacket expired = new ActorInfoPacket();
        expired.setId(2L);
        expired.setOrigin("渡口");
        expired.setStatus("expired");
        when(packetRepository.findByProjectId(1L)).thenReturn(List.of(active, expired));
        when(packetRepository.findByProjectIdAndStatus(1L, "active")).thenReturn(List.of(active));
        when(packetRepository.findByProjectIdAndStatus(1L, "expired")).thenReturn(List.of(expired));

        // 不过滤
        assertEquals(2, service.queryPackets(1L, null, null).size());
        // 仅 active
        List<ActorInfoPacket> actives = service.queryPackets(1L, null, false);
        assertEquals(1, actives.size());
        assertEquals("active", actives.get(0).getStatus());
        // 仅 expired
        assertEquals(1, service.queryPackets(1L, null, true).size());
        // 按区域（origin 精确）
        assertEquals(1, service.queryPackets(1L, "集市", null).size());
        assertEquals(0, service.queryPackets(1L, "不存在", null).size());
        // 按扩散到达区域
        ActorInfoDiffusion d = new ActorInfoDiffusion();
        d.setRegion("山神庙");
        when(diffusionRepository.findByPacketId(1L)).thenReturn(List.of(d));
        when(diffusionRepository.findByPacketId(2L)).thenReturn(List.of());
        assertEquals(1, service.queryPackets(1L, "山神庙", null).size());
    }

    @Test
    void queryDiffusion_byPacketOrProject() {
        ActorInfoDiffusion d1 = new ActorInfoDiffusion();
        d1.setId(1L);
        d1.setPacketId(1L);
        d1.setReachedGameSecond(86400L);
        ActorInfoDiffusion d2 = new ActorInfoDiffusion();
        d2.setId(2L);
        d2.setPacketId(2L);
        d2.setReachedGameSecond(129600L);
        when(diffusionRepository.findByPacketId(1L)).thenReturn(List.of(d1));
        when(diffusionRepository.findByProjectId(1L)).thenReturn(List.of(d2, d1));

        assertEquals(1, service.queryDiffusion(1L, 1L).size());
        assertEquals(2, service.queryDiffusion(1L, null).size());
        assertEquals(86400L, service.queryDiffusion(1L, null).get(0).getReachedGameSecond(),
                "按到达时刻升序");
    }

    // ==================== P2-8 信息包去重 ====================

    /** 同一个包标识（内容/来源的确定性哈希）已存在 → 复用既有 id，不再落第二个副本。 */
    @Test
    void publishPacketReusesExistingPacketWithSameInfoId() {
        ActorInfoPacket existing = new ActorInfoPacket();
        existing.setId(77L);
        when(packetRepository.findTopByProjectIdAndInfoId(any(), any())).thenReturn(Optional.of(existing));

        Long id = service.publishPacket(1L, 88L, "邻镇有人开始收茧，价还给得高", "npc:3",
                "location", 0.8, "集市", "rumor:cocoon", 86400L);

        assertEquals(77L, id, "命中同标识包应复用");
        verify(packetRepository, never()).save(any(ActorInfoPacket.class));
    }

    /** 同一事实 + 同一来源事件已有活跃包（正文措辞不同）→ 复用，不重复扩散。 */
    @Test
    void publishPacketReusesActivePacketForSameFactAndSource() {
        ActorInfoPacket existing = new ActorInfoPacket();
        existing.setId(88L);
        existing.setSourceEventId(88L);
        when(packetRepository.findByProjectIdAndFactKeyAndStatus(1L, "rumor:cocoon", "active"))
                .thenReturn(List.of(existing));

        Long id = service.publishPacket(1L, 88L, "还是收茧那件事，换了句话", "npc:3",
                "location", 0.8, "集市", "rumor:cocoon", 86400L);

        assertEquals(88L, id, "同源事实应复用活跃包");
        verify(packetRepository, never()).save(any(ActorInfoPacket.class));
    }

    /** 没有重复 → 正常落库并返回新 id（去重不能把真消息也挡掉）。 */
    @Test
    void publishPacketSavesWhenNoDuplicate() {
        when(packetRepository.save(any(ActorInfoPacket.class))).thenAnswer(inv -> {
            ActorInfoPacket p = inv.getArgument(0);
            p.setId(99L);
            return p;
        });

        Long id = service.publishPacket(1L, 90L, "铁料还没到，炉子凉了三天", "npc:5",
                "location", 0.9, "铁匠铺", "rumor:iron", 86400L);

        assertEquals(99L, id);
        verify(packetRepository).save(any(ActorInfoPacket.class));
    }

    // ==================== 辅助构造 ====================

    private ActorWorldLocation location(Long id, String name) {
        ActorWorldLocation l = new ActorWorldLocation();
        l.setId(id);
        l.setProjectId(1L);
        l.setName(name);
        return l;
    }

    private static CharacterProfileView profile(long id, String location) {
        return new CharacterProfileView(id, "角色" + id, null, null, null, null, null, null, null,
                false, null, null, "common", location, null, null, null, null, false, false, 1L);
    }

    private static SandboxNpcPosition position(String ref, Double x, Double z) {
        return new SandboxNpcPosition(ref, x, z);
    }
}
