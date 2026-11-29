package com.holzyn.actor.domain.agent.perception;

import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.npc.profile.repository.ActorCharacterRepository;
import com.holzyn.actor.domain.npc.profile.service.NpcTypeResolver;
import com.holzyn.actor.domain.npc.relation.repository.ActorCharacterRelationRepository;
import com.holzyn.actor.domain.world.service.WorldClockService;
import com.holzyn.actor.shared.dto.MapMovementView;
import com.holzyn.actor.shared.dto.MapPathView;
import com.holzyn.actor.shared.dto.MapPlaceView;
import com.holzyn.actor.shared.dto.SpatialFixView;
import com.holzyn.actor.shared.port.MovementPort;
import com.holzyn.actor.shared.port.SpatialQueryPort;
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
 * 空间段与空间约束段（2026-11-04 实跑事故后补的护栏）。
 *
 * <p><b>守的是什么</b>：实测出现过「正走在去河神庙的路上（从铁匠铺出发）」——坐标来自权威行
 * （米制地图），在途描述却读沙盘移动行（0..500 的另一套坐标），于是方向与出发点分别来自两套
 * 数据，模型跟着这句话走了。另一个护栏是【空间约束】：环境进了 prompt 却没改变决策
 * （反事实实验 TVD 2.4%~9.6%），因为它只是叙述、不是规则。</p>
 *
 * <p><b> 改口径</b>：本类原先直接注入 map 的四个读服务并组装实体（{@code NpcSpatialView} +
 * 五个仓储 + {@code ActorNpcPath}/{@code ActorMovement}）。B6 之后感知只认契约，所以这里改成
 * mock {@link SpatialQueryPort} / {@link MovementPort} 并直接构造 <b>契约值</b>——
 * 断言从「仓储返回什么实体」变成「端口给出什么事实」，也就是说：<b>下面每一条期望，都只依赖
 * 契约字段，不依赖 map 内部怎么存</b>。</p>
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
        //：营生属性改走 P104 端口（真适配器，规则与生产同源）
        ReflectionTestUtils.setField(service, "provisionQueryPort",
                new com.holzyn.actor.domain.item.plugin.ProvisionQueryPortAdapter());
        // 候选/附近他人默认空：这些断言只关心「在途描述与坐标同源」
        when(spatialPort.candidates(anyLong(), anyDouble(), anyDouble(), anyInt())).thenReturn(List.of());
        when(spatialPort.nearbyAuthority(anyLong(), anyDouble(), anyDouble(),
                anyString(), anyDouble(), anyInt())).thenReturn(List.of());
    }

    /** 权威侧坐标（米制）：来源标 authority，感知据此决定「反查走哪套坐标」。 */
    private SpatialFixView authorityFix(String featureCode) {
        return new SpatialFixView("npc:5", null, 543.0, 636.0, 0d, featureCode, 1000L, 1000L,
                "static", null, false, SpatialFixView.SOURCE_AUTHORITY);
    }

    /** 权威侧在途路径行：米制坐标 + 出发/到达时刻 + 折线点列。 */
    private MapPathView path(String toRef, String pointsJson) {
        return new MapPathView(1L, 1L, 1L, "npc:5", pointsJson, null, 1000L, 1660L,
                null, toRef, MovementPort.REASON_PLAN, "walking", 0);
    }

    /** 沙盘移动行（格制）：只有目标名与起终点，感知只在「坐标来自沙盘」时才读它。 */
    private MapMovementView sandboxMove(String targetName) {
        return new MapMovementView(1L, 1L, "npc:5", 0d, 0d, 10d, 10d, 900L, 1600L, 0.05,
                MapMovementView.STATUS_WALKING, MovementPort.REASON_DECISION, null, targetName);
    }

    /** 地点视图：约束段读的四个判定（可辨认/室内/有住户/是不是我家）。 */
    private MapPlaceView place(String featureCode, String name, String category,
                               boolean hasHome, boolean mine) {
        return new MapPlaceView(featureCode, name, category, false, hasHome, mine);
    }

    // ==================== 在途描述必须与坐标同源 ====================

    /**
     * 坐标走权威行时，「正走去哪」只能读权威侧路径行——沙盘移动行的目标绝不能出现在句子里。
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
     * 权威行没有在途路径时，不能说「正走在路上」——人在原地，就老实说在哪儿。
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
     * 路径行还挂着 walking，但人已经被摆到别处（几何上离路径 20 米开外）——不许再念「正走在路上」。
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

    // ==================== 空间约束：环境从叙述变成规则 ====================

    /** 别人的住处：必须给出「不是你家、进门先敲门」这类可执行约束。 */
    @Test
    void spatialConstraintWarnsWhenAtOthersHome() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_home_62")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("f_home_62", "阿珍家", "民居", true, false));

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).startsWith("【空间约束】你在阿珍家");
        assertThat(text).contains("不是你家");
        assertThat(text).contains("敲门");
        // 2026-11-05：约束之外还要给「可做/不可做」的判据（打分模型只吃后者）
        assertThat(text).contains("【空间选项】");
        assertThat(text).contains("不可做：自己推门进去");
    }

    /** 自己家：同一句「进屋拿凿子」在这里是正当的，约束必须说「可以自由进出」。 */
    @Test
    void spatialConstraintAllowsOwnHome() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_home_5")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("f_home_5", "老吴家", "民居", true, true));

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).contains("自己的住处");
        assertThat(text).contains("自由进出");
        assertThat(text).contains("【空间选项】");
        assertThat(text).contains("可做：自由进出");
        assertThat(text).doesNotContain("自己推门进去");
    }

    /** 陌生地方（要素缺失）：降级为一句「先认清这里是谁的地界」，不许返回半截话。 */
    @Test
    void spatialConstraintDegradesWhenFeatureMissing() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_unknown")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("", "", null, false, false));
        when(spatialPort.featureName(1L, "f_unknown")).thenReturn(null);

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).startsWith("【空间约束】");
        assertThat(text).contains("再动手");
    }

    /** 没有坐标就没有约束段（不猜、不编）。 */
    @Test
    void spatialConstraintEmptyWhenNoPosition() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.empty());
        assertThat(service.spatialConstraint(1L, "npc:5", 1000L)).isEmpty();
    }

    /**
     * 集市：可做清单里必须出现「买卖」。
     *
     * <p>整世界长跑实测：站在集市上的角色读到的可做清单是「停留、说话、观望、歇脚」，
     * 432 条决策里只有 1 条含「买」、0 笔成交。选项句是模型唯一能对照的判据，
     * 缺了它 I2 的市场在真实世界里等于不存在。</p>
     */
    @Test
    void spatialConstraintOffersTradeAtShop() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_market")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("f_market", "集市", "公共", false, false));

        com.holzyn.actor.shared.dto.WorldLocationView loc = new com.holzyn.actor.shared.dto.WorldLocationView(
                8L, "集市", "outdoor", null, null, null, null, null, null, null);
        com.holzyn.actor.shared.port.LocationQueryPort locationRepository =
                mock(com.holzyn.actor.shared.port.LocationQueryPort.class);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(loc));
        ReflectionTestUtils.setField(service, "locationQueryPort", locationRepository);

        com.holzyn.actor.shared.port.InventoryPort port =
                mock(com.holzyn.actor.shared.port.InventoryPort.class);
        when(port.list(1L, "loc:8")).thenReturn(List.of(
                new com.holzyn.actor.shared.dto.ItemView("面包", "面包", "food", 10, 100, null, null)));
        ReflectionTestUtils.setField(service, "inventoryPort", port);
        com.holzyn.actor.shared.port.ItemPolicyPort itemPolicy =
                mock(com.holzyn.actor.shared.port.ItemPolicyPort.class);
        when(itemPolicy.itemEnabled()).thenReturn(true);
        ReflectionTestUtils.setField(service, "itemPolicyPort", itemPolicy);

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).contains("可做：问价、买东西");
        assertThat(text).contains("柜台上有货");
        assertThat(text).contains("不可做：自己进后堂取货");
    }

    /** 自家院子：可做清单要提一句「缺什么去集市买」（角色在家也得想起去买东西）。 */
    @Test
    void spatialConstraintPointsToMarketFromHome() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_home_5")));
        when(spatialPort.placeAt(1L, "npc:5")).thenReturn(place("f_home_5", "老吴家", "民居", true, true));

        com.holzyn.actor.shared.dto.WorldLocationView shop = new com.holzyn.actor.shared.dto.WorldLocationView(
                8L, "集市", "outdoor", null, null, null, null, null, null, null);
        com.holzyn.actor.shared.port.LocationQueryPort locationRepository =
                mock(com.holzyn.actor.shared.port.LocationQueryPort.class);
        when(locationRepository.locationsOf(1L)).thenReturn(List.of(shop));
        ReflectionTestUtils.setField(service, "locationQueryPort", locationRepository);

        String text = service.spatialConstraint(1L, "npc:5", 1000L);

        assertThat(text).contains("可做：自由进出");
        assertThat(text).contains("去「集市」买");
    }

    // ==================== 玩家化身：NPC 的「所见」里要有他 ====================

    /**
     * 玩家与角色站在同一个地点：驻留描述里必须出现「{名字}也在这里」。
     *
     * <p><b>为什么这条必须存在</b>：NPC 的所见里若只有别的人物而没有用户本人，角色就会当着你的面
     * 聊「今天没人来过」——那不是沉浸感问题，是事实错了。</p>
     */
    @Test
    void playerPresenceAppearsWhenAtSamePlace() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_blacksmith_19")));
        when(spatialPort.featureName(1L, "f_blacksmith_19")).thenReturn("铁匠铺");
        when(spatialPort.walkingPathOf(1L, "npc:5")).thenReturn(Optional.empty());
        com.holzyn.actor.shared.port.PlayerAvatarPort avatarPort =
                mock(com.holzyn.actor.shared.port.PlayerAvatarPort.class);
        when(avatarPort.presentOf(1L)).thenReturn(Optional.of(new com.holzyn.actor.shared.dto.AvatarView(
                1L, "阿禾", null, "铁匠铺", 543.0, 636.0, 1000L, List.of())));
        ReflectionTestUtils.setField(service, "playerAvatarPort", avatarPort);

        String text = (String) ReflectionTestUtils.invokeMethod(service, "spatialSegment", 1L, "npc:5", 1000L);

        assertThat(text).contains("在铁匠铺");
        assertThat(text).contains("阿禾也在这里");
    }

    /** 玩家在别处（或没进入世界）：驻留描述里不能凭空多出一个人。 */
    @Test
    void playerPresenceAbsentWhenAtOtherPlace() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_blacksmith_19")));
        when(spatialPort.featureName(1L, "f_blacksmith_19")).thenReturn("铁匠铺");
        when(spatialPort.walkingPathOf(1L, "npc:5")).thenReturn(Optional.empty());
        com.holzyn.actor.shared.port.PlayerAvatarPort avatarPort =
                mock(com.holzyn.actor.shared.port.PlayerAvatarPort.class);
        when(avatarPort.presentOf(1L)).thenReturn(Optional.of(new com.holzyn.actor.shared.dto.AvatarView(
                1L, "阿禾", null, "河神庙", 120.0, 80.0, 1000L, List.of())));
        ReflectionTestUtils.setField(service, "playerAvatarPort", avatarPort);

        String text = (String) ReflectionTestUtils.invokeMethod(service, "spatialSegment", 1L, "npc:5", 1000L);

        assertThat(text).contains("在铁匠铺");
        assertThat(text).doesNotContain("也在这里");
    }

    /**
     * 陪着她一起站在同一个地方：驻留描述里要与玩家并列出现她的名字。
     *
     * <p>她走进世界后是「跟着你」的。跟随若只体现在地图上的一个点，NPC 的所见里就只有你一个人——
     * 角色会当着她的面说「今天只有你一个」，那不是沉浸感的问题，是事实错了。</p>
     */
    @Test
    void companionPresenceAppearsWithPlayer() {
        when(spatialPort.fixOf(eq(1L), eq("npc:5"), any())).thenReturn(Optional.of(authorityFix("f_blacksmith_19")));
        when(spatialPort.featureName(1L, "f_blacksmith_19")).thenReturn("铁匠铺");
        when(spatialPort.walkingPathOf(1L, "npc:5")).thenReturn(Optional.empty());
        com.holzyn.actor.shared.port.PlayerAvatarPort avatarPort =
                mock(com.holzyn.actor.shared.port.PlayerAvatarPort.class);
        when(avatarPort.presentOf(1L)).thenReturn(Optional.of(new com.holzyn.actor.shared.dto.AvatarView(
                1L, "阿禾", null, "铁匠铺", 543.0, 636.0, 1000L, List.of())));
        ReflectionTestUtils.setField(service, "playerAvatarPort", avatarPort);
        com.holzyn.actor.shared.port.CompanionPresencePort companionPort =
                mock(com.holzyn.actor.shared.port.CompanionPresencePort.class);
        when(companionPort.presentAt(1L)).thenReturn(List.of(
                new com.holzyn.actor.shared.dto.CompanionPresenceView(1L, 8L, "小鱼", "铁匠铺",
                        543.0, 636.0, true, true, 1000L, 1000L),
                new com.holzyn.actor.shared.dto.CompanionPresenceView(1L, 9L, "阿雀", "河神庙",
                        120.0, 80.0, true, true, 1000L, 1000L),
                new com.holzyn.actor.shared.dto.CompanionPresenceView(1L, 10L, "影子", "铁匠铺",
                        543.0, 636.0, true, false, 1000L, 1000L)));
        ReflectionTestUtils.setField(service, "companionPresencePort", companionPort);

        String text = (String) ReflectionTestUtils.invokeMethod(service, "spatialSegment", 1L, "npc:5", 1000L);

        assertThat(text).contains("阿禾、小鱼也在这里");
        assertThat(text).doesNotContain("阿雀");
        assertThat(text).doesNotContain("影子", "关掉可见性的人不该出现在 NPC 的所见里");
    }
}
