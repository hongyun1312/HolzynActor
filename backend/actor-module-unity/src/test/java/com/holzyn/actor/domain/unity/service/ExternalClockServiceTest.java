package com.holzyn.actor.domain.unity.service;

import com.holzyn.actor.domain.unity.config.UnityProperties;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.unity.service.ExternalClockService;

/**
 * 外部时钟服务单元测试（U 轨道 U1，domain/unity/service）——时钟权威切换核心。
 * <p>职责：验证——上报驱动推进（引擎从旧位置模拟到新位置）、防回退（只进不退）、
 * 幂等（同位置不重复模拟）、步长封顶、速率透传、未启用/未连接/参数无效拒绝。</p>
 * <p> 起世界侧事实全部经 {@link WorldRuntimePort}：本套件验证的是<b>本服务的判定与编排</b>
 * （钳制/封顶/状态透传），端口内部（时钟行读写、引擎 simulate）由 world 侧自己的测试守。
 * 这正是端口化的目的——迁移前后用例逐条对应，只把「假对象」从仓库/引擎换成契约。</p>
 */
class ExternalClockServiceTest {

    private UnityProperties props;
    private UnitySessionRegistry sessionRegistry;
    private WorldRuntimePort worldRuntimePort;
    private ExternalClockService service;

    @BeforeEach
    void setUp() {
        props = new UnityProperties();
        sessionRegistry = Mockito.mock(UnitySessionRegistry.class);
        worldRuntimePort = Mockito.mock(WorldRuntimePort.class);
        service = new ExternalClockService(props, sessionRegistry, worldRuntimePort);
    }

    private void connect() {
        when(sessionRegistry.isConnected(37L)).thenReturn(true);
        when(worldRuntimePort.currentGameSecond(37L)).thenReturn(1000L);
    }

    @Test
    void disabled() {
        props.setEnabled(false);
        var r = service.applyClockReportSync(37L, 2000L, null);
        assertEquals("disabled", r.status());
        verify(worldRuntimePort, never()).advanceTo(anyLong(), anyLong());
    }

    @Test
    void invalidParams() {
        when(sessionRegistry.isConnected(37L)).thenReturn(true);
        var r = service.applyClockReportSync(37L, null, null);
        assertEquals("invalid", r.status());
        var r2 = service.applyClockReportSync(null, 100L, null);
        assertEquals("invalid", r2.status());
    }

    @Test
    void externalInactive() {
        when(sessionRegistry.isConnected(37L)).thenReturn(false);
        var r = service.applyClockReportSync(37L, 2000L, null);
        assertEquals("external_inactive", r.status());
        verify(worldRuntimePort, never()).advanceTo(anyLong(), anyLong());
    }

    @Test
    void rejectsRegression() {
        connect();
        var r = service.applyClockReportSync(37L, 500L, null);
        assertEquals("rejected", r.status());
        assertEquals(1000L, r.fromSecond(), "当前位置");
        assertEquals(500L, r.toSecond(), "上报目标");
        verify(worldRuntimePort, never()).advanceTo(anyLong(), anyLong());
    }

    @Test
    void idleOnSamePosition() {
        connect();
        var r = service.applyClockReportSync(37L, 1000L, null);
        assertEquals("idle", r.status());
        verify(worldRuntimePort, never()).advanceTo(anyLong(), anyLong());
    }

    @Test
    void appliesAndAdvances() {
        connect();
        when(worldRuntimePort.advanceTo(eq(37L), eq(3600L))).thenReturn("advanced");
        var r = service.applyClockReportSync(37L, 3600L, null);
        assertEquals("advanced", r.status());
        assertTrue(r.advanced());
        assertEquals(1000L, r.fromSecond());
        assertEquals(3600L, r.toSecond());
        verify(worldRuntimePort).advanceTo(37L, 3600L);
    }

    @Test
    void capsHugeStep() {
        connect();
        long maxStep = props.getClock().getMaxCatchUpGameSeconds(); // 默认 86400
        long huge = 1000L + maxStep * 2;
        when(worldRuntimePort.advanceTo(eq(37L), eq(1000L + maxStep))).thenReturn("advanced");
        var r = service.applyClockReportSync(37L, huge, null);
        assertEquals("advanced", r.status(), "封顶后仍推进到 当前+上限");
        assertEquals(1000L + maxStep, r.toSecond(), "封顶目标 = 当前 + 单次上限");
        verify(worldRuntimePort).advanceTo(37L, 1000L + maxStep);
    }

    @Test
    void ratePassthrough() {
        connect();
        when(worldRuntimePort.applyRate(37L, 60)).thenReturn(true);
        when(worldRuntimePort.advanceTo(anyLong(), anyLong())).thenReturn("advanced");
        service.applyClockReportSync(37L, 2000L, 60);
        verify(worldRuntimePort).applyRate(37L, 60);
    }

    @Test
    void rateIgnoredWhenOutOfRange() {
        connect();
        when(worldRuntimePort.advanceTo(anyLong(), anyLong())).thenReturn("advanced");
        service.applyClockReportSync(37L, 2000L, 0);
        verify(worldRuntimePort, never()).applyRate(eq(37L), eq(0));
    }

    @Test
    void engineResultPassthrough() {
        connect();
        when(worldRuntimePort.advanceTo(anyLong(), anyLong())).thenReturn("paused");
        var r = service.applyClockReportSync(37L, 2000L, null);
        assertEquals("paused", r.status(), "引擎暂停语义透传");
        assertFalse(r.advanced());
    }

    @Test
    void externalClockActiveFlag() {
        assertFalse(service.isExternalClockActive(37L), "未连接=外部时钟未激活");
        when(sessionRegistry.isConnected(37L)).thenReturn(true);
        assertTrue(service.isExternalClockActive(37L), "连接=外部时钟激活");
        props.setEnabled(false);
        assertFalse(service.isExternalClockActive(37L), "总开关关闭=不激活");
    }
}
