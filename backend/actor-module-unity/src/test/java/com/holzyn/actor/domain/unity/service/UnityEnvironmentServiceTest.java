package com.holzyn.actor.domain.unity.service;

import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.map.SandboxSsePort;
import com.holzyn.actor.shared.port.agent.StimulusPort;
import com.holzyn.actor.shared.port.world.WorldEnvironmentPort;
import com.holzyn.actor.shared.port.world.WorldEventPublishPort;
import com.holzyn.actor.shared.port.world.WorldRuntimePort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import tools.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.unity.service.UnityEnvironmentService;

/**
 * Unity 环境适配服务单元测试（domain/unity/service， 端口化后）。
 *
 * <p><b>为什么测试不再 mock JPA 仓储</b>：帧天气的读写在迁移后由 {@link WorldEnvironmentPort} 承担，
 * 本服务的职责收窄为「合并上报字段 + 校验 + 提交后联动」。测试用端口替身保存「当前帧天气」，
 * 断言合并后的 JSON ——这正是本服务自己产出的东西。仓储行为属于
 * {@code WorldEnvironmentPortAdapter} 的测试域。</p>
 */
class UnityEnvironmentServiceTest {

    private static final long PROJECT = 37L;

    private final ObjectMapper mapper = new ObjectMapper();

    /** 端口替身：当前生效帧天气（null=无帧） */
    private String activeWeather;

    /** 端口替身：最后一次写入的天气 JSON */
    private String writtenWeather;

    private WorldEnvironmentPort environmentPort;
    private WorldEventPublishPort eventPublishPort;
    private StimulusPort stimulusPort;
    private SandboxSsePort sandboxSsePort;
    private UnityEnvironmentService service;

    @BeforeEach
    void setUp() {
        activeWeather = null;
        writtenWeather = null;
        environmentPort = Mockito.mock(WorldEnvironmentPort.class);
        eventPublishPort = Mockito.mock(WorldEventPublishPort.class);
        WorldRuntimePort worldRuntimePort = Mockito.mock(WorldRuntimePort.class);
        IdentityPort identityPort = Mockito.mock(IdentityPort.class);
        stimulusPort = Mockito.mock(StimulusPort.class);
        sandboxSsePort = Mockito.mock(SandboxSsePort.class);

        when(environmentPort.activeWeatherJson(PROJECT)).thenAnswer(inv -> activeWeather);
        doAnswer(inv -> {
            writtenWeather = inv.getArgument(1);
            activeWeather = writtenWeather;
            return writtenWeather;
        }).when(environmentPort).overrideWeather(eq(PROJECT), anyString());
        when(worldRuntimePort.currentGameSecond(PROJECT)).thenReturn(3600L);
        when(identityPort.currentUserId()).thenReturn(1L);

        service = new UnityEnvironmentService(environmentPort, mapper, eventPublishPort,
                identityPort, worldRuntimePort, stimulusPort, sandboxSsePort);
    }

    @Test
    void invalidParams() {
        var r = service.applyEnvironmentReport(PROJECT, null, null, null);
        assertEquals("invalid", r.status());
        var r2 = service.applyEnvironmentReport(PROJECT, "  ", 25.0, null);
        assertEquals("invalid", r2.status());
        verify(environmentPort, never()).overrideWeather(anyLong(), anyString());
    }

    @Test
    void noFrame() {
        var r = service.applyEnvironmentReport(PROJECT, "雷雨", 25.0, "南风2级");
        assertEquals("no_frame", r.status());
        verify(environmentPort, never()).overrideWeather(anyLong(), anyString());
        verify(eventPublishPort, never()).publish(anyLong(), anyLong(), any());
    }

    @Test
    void appliesAndOverwritesFrameWeather() {
        activeWeather = "{\"主区域\":{\"condition\":\"晴\",\"temperature\":28.0,\"wind\":\"东风3级\"}}";

        var r = service.applyEnvironmentReport(PROJECT, "雷雨", 25.0, "南风2级");
        assertTrue(r.applied());
        assertEquals("雷雨", r.condition());

        assertTrue(writtenWeather.contains("\"condition\":\"雷雨\""), "天气覆盖");
        assertTrue(writtenWeather.contains("\"temperature\":25.0"), "气温覆盖");
        assertTrue(writtenWeather.contains("\"wind\":\"南风2级\""), "风力覆盖");
    }

    @Test
    void keepsUnreportedFields() {
        activeWeather = "{\"主区域\":{\"condition\":\"晴\",\"temperature\":28.0,\"wind\":\"东风3级\"}}";

        // 只上报天气：温度/风保留
        var r = service.applyEnvironmentReport(PROJECT, "阴", null, null);
        assertTrue(r.applied());
        assertTrue(writtenWeather.contains("\"condition\":\"阴\""));
        assertTrue(writtenWeather.contains("\"temperature\":28.0"), "未上报温度保留帧温");
        assertTrue(writtenWeather.contains("\"wind\":\"东风3级\""), "未上报风保留帧风");
    }

    @Test
    void firstRegionFallbackAndCreate() {
        // 帧无「主区域」→ 取首个区域
        activeWeather = "{\"灵溪河\":{\"condition\":\"晴\"}}";
        service.applyEnvironmentReport(PROJECT, "雨", null, null);
        assertTrue(writtenWeather.contains("\"灵溪河\""), "落到首个区域");
        assertTrue(writtenWeather.contains("\"condition\":\"雨\""));

        // 空对象 → 新建「主区域」
        activeWeather = "{}";
        service.applyEnvironmentReport(PROJECT, "雪", null, null);
        assertTrue(writtenWeather.contains("\"主区域\""), "空帧新建主区域");
        assertTrue(writtenWeather.contains("\"condition\":\"雪\""));
    }

    @Test
    void conditionTruncated() {
        activeWeather = "{\"主区域\":{\"condition\":\"晴\"}}";
        String longCondition = "晴转多云局部地区有雷阵雨伴有短时强降水冰雹";
        service.applyEnvironmentReport(PROJECT, longCondition, null, null);
        assertTrue(writtenWeather.contains("\"condition\":\"" + longCondition.substring(0, 20) + "\""),
                "超长天气文本截断到 20 字");
    }
}
