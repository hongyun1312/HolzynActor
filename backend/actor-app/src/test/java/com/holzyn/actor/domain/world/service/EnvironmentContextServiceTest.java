package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.shared.dto.ai.AiChatRequest;
import com.holzyn.actor.shared.dto.ai.AiChatResult;
import com.holzyn.actor.domain.agent.runtime.AiIntensityGate;
import com.holzyn.actor.domain.world.config.EnvironmentProperties;
import com.holzyn.actor.domain.world.entity.ActorWorldFrame;
import com.holzyn.actor.domain.world.repository.ActorWorldFrameRepository;
import com.holzyn.actor.shared.view.EnvironmentContextVO;
import com.holzyn.actor.shared.port.AiGateway;
import com.holzyn.actor.shared.port.ai.AiIntensityPort;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.PromptCatalog;
import com.holzyn.actor.shared.port.TraceContextPort;
import com.holzyn.actor.shared.port.UsageMeter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.world.service.WorldClockService;

/**
 * Unit tests for the unified environment context service (time and season system and, domain/world/service, same
 * package).
 *
 * Verifies the day and night model, where 18:00 is already dark in winter but still light in summer, which is the
 * example the user gave, together with the static phase boundaries of night, morning, day and dusk; the felt
 * temperature, which combines air temperature with a phase correction and prefers a frame temperature while falling
 * back to the seasonal baseline plus a weather correction; the environment status text from deterministic templates,
 * such as a pitch black winter night, a hot summer day and a snow or rain clause, plus the sensory tags; the shape of
 * the injected segment text; and the AI polish, where an asynchronous pre-generation hits the cache with source
 * ai-cached, a miss falls back to the template, and a daily budget that runs out makes no calls at all.
 *
 * Design reference: the memory system refactor and world time and season system design V1.0, sections 5.2 and 5.3.
 */
class EnvironmentContextServiceTest {

    private ActorWorldFrameRepository frameRepository;
    private EnvironmentProperties props;
    private PromptCatalog promptTemplateService;
    private AiGateway aiChatGateway;
    private UsageMeter usageLogService;
    private TraceContextPort traceContextPort;
    private EnvironmentContextService service;

    @BeforeEach
    void setUp() {
        frameRepository = mock(ActorWorldFrameRepository.class);
        props = new EnvironmentProperties();
        promptTemplateService = mock(PromptCatalog.class);
        aiChatGateway = mock(AiGateway.class);
        usageLogService = mock(UsageMeter.class);
        traceContextPort = mock(TraceContextPort.class);
        service = new EnvironmentContextService(frameRepository, props, promptTemplateService,
                aiChatGateway, usageLogService, traceContextPort);
        IdentityPort c = mock(IdentityPort.class);
        when(c.currentUserId()).thenReturn(1L);
        ReflectionTestUtils.setField(service, "currentUserProvider", c);
        org.mockito.Mockito.doAnswer(inv -> {
            ((Runnable) inv.getArgument(2)).run();
            return null;
        }).when(traceContextPort).traceScope(anyString(), any(), any());
        when(promptTemplateService.render(any(), any(), anyString(), any())).thenReturn("prompt");
        when(promptTemplateService.systemMessage(any(), any(), anyString(), any())).thenReturn("system");
        com.holzyn.actor.testsupport.PortStubs.fill(service);
    }

    /** No active frame, so weather and temperature stay empty and the seasonal baseline plus corrections apply. */
    private void noFrame() {
        when(frameRepository.findByProjectIdAndStatus(any(), any())).thenReturn(List.of());
    }

    /** Builds an active frame that carries the weather of the main region. */
    private void frameWeather(String weatherJson) {
        ActorWorldFrame f = new ActorWorldFrame();
        f.setId(10L);
        f.setProjectId(1L);
        f.setGameDay(10L);
        f.setStatus("active");
        f.setWeatherJson(weatherJson);
        when(frameRepository.findByProjectIdAndStatus(1L, "active")).thenReturn(List.of(f));
    }

    // ==================== Day and night model, following the user example of a pitch black winter 18:00 against a still bright summer 18:00 ====================

    @Test
    void computeContext_winter18hNight() {
        // Winter, November, 18:00, so gameSecond is 10*30*86400 + 18*3600
        Long second = 10L * 30L * 86400L + 18L * 3600L;
        frameWeather("{\"主区域\":{\"condition\":\"小雪\",\"temperature\":-5,\"wind\":\"北风\"}}");

        EnvironmentContextVO vo = service.computeContext(1L, second);

        assertEquals(SeasonService.WINTER, vo.getSeason());
        assertEquals("冬", vo.getSeasonName());
        assertEquals(11, vo.getMonth());
        assertEquals(18, vo.getHourOfDay());
        assertEquals("night", vo.getPhase(), "冬 18:00 日落 17:30 后 → 夜（用户示例：已全黑）");
        assertEquals("夜晚", vo.getPhaseName());
        assertEquals("小雪", vo.getWeather());
        assertEquals(-5.0, vo.getTempC(), "帧温优先");
        assertEquals(-8.0, vo.getFeelsLikeC(), "体感 = 气温 −5 + 夜 −3");
        assertTrue(vo.getDesc().contains("冬"), "环境文本应带季节: " + vo.getDesc());
        assertTrue(vo.getSensory().contains("天色全黑"), "夜感官: " + vo.getSensory());
        assertTrue(vo.getSensory().contains("下着雪"), "雪感官: " + vo.getSensory());
        assertEquals("template", vo.getSource());
    }

    @Test
    void computeContext_summer18hDay() {
        // Summer, June, 18:00, so gameSecond is 5*30*86400 + 18*3600
        Long second = 5L * 30L * 86400L + 18L * 3600L;
        frameWeather("{\"主区域\":{\"condition\":\"晴\",\"temperature\":31,\"wind\":\"南风\"}}");

        EnvironmentContextVO vo = service.computeContext(1L, second);

        assertEquals(SeasonService.SUMMER, vo.getSeason());
        assertEquals("day", vo.getPhase(), "夏 18:00 日落 20:00 前 → 昼（用户示例：天还亮）");
        assertEquals(31.0, vo.getTempC());
        assertEquals(31.0, vo.getFeelsLikeC(), "昼时段体感修正 0");
        assertTrue(vo.getDesc().contains("夏"), "环境文本应带季节: " + vo.getDesc());
        assertTrue(vo.getDesc().contains("晚霞") || vo.getDesc().contains("日头"), "夏日昼文本: " + vo.getDesc());
    }

    @Test
    void phaseOf_boundaries() {
        assertEquals("night", EnvironmentContextService.phaseOf(0, 360, 1110));
        assertEquals("dawn", EnvironmentContextService.phaseOf(330, 360, 1110), "日出前 30 分=晨");
        assertEquals("dawn", EnvironmentContextService.phaseOf(419, 360, 1110), "日出后 60 分内=晨");
        assertEquals("day", EnvironmentContextService.phaseOf(420, 360, 1110), "日出后 60 分起=昼");
        assertEquals("day", EnvironmentContextService.phaseOf(1000, 360, 1110));
        assertEquals("dusk", EnvironmentContextService.phaseOf(1050, 360, 1110), "日落前 60 分=昏");
        assertEquals("night", EnvironmentContextService.phaseOf(1110, 360, 1110), "日落起=夜");
    }

    // ==================== Felt temperature ====================

    @Test
    void computeContext_noFrameTempFallsBackToSeasonBase() {
        // No frame temperature: the summer midpoint of 30 plus 2 for clear skies gives 32, with no daytime correction
        Long second = 5L * 30L * 86400L + 12L * 3600L;
        frameWeather("{\"主区域\":{\"condition\":\"晴\"}}");

        EnvironmentContextVO vo = service.computeContext(1L, second);

        assertEquals(32.0, vo.getTempC(), "无帧温 → 季基准 mid=30 + 晴 +2");
        assertEquals(32.0, vo.getFeelsLikeC());
    }

    @Test
    void computeContext_winterNightFeelsLikeCorrection() {
        // A winter night without a frame temperature: the midpoint of 0.5 minus 8 for snow gives -7.5, and the night
        // correction of -3 makes the felt temperature -10.5
        Long second = 10L * 30L * 86400L + 23L * 3600L;
        frameWeather("{\"主区域\":{\"condition\":\"雪\"}}");

        EnvironmentContextVO vo = service.computeContext(1L, second);

        assertEquals(-7.5, vo.getTempC());
        assertEquals(-10.5, vo.getFeelsLikeC(), "夜 −3 修正");
        assertTrue(vo.getSensory().contains("有些冷") || vo.getSensory().contains("寒冷刺骨"), "冷感官");
    }

    // ==================== Environment text templates ====================

    @Test
    void templateDesc_winterDuskSnow() {
        String desc = EnvironmentContextService.templateDesc(SeasonService.WINTER, "dusk", "小雪", "北风", -9.0);
        assertTrue(desc.contains("冬"), desc);
        assertTrue(desc.contains("全黑"), "冬昏=天已全黑: " + desc);
        assertTrue(desc.contains("飘着雪"), "雪补句: " + desc);
    }

    @Test
    void templateDesc_summerDayHot() {
        String desc = EnvironmentContextService.templateDesc(SeasonService.SUMMER, "day", "晴", null, 35.0);
        assertTrue(desc.contains("热浪") || desc.contains("酷热"), "夏昼热文本: " + desc);
    }

    @Test
    void sensoryOf_tags() {
        assertTrue(EnvironmentContextService.sensoryOf("night", "雪", "北风", -12.0).contains("寒冷刺骨"));
        assertTrue(EnvironmentContextService.sensoryOf("dusk", "雨", null, 20.0).contains("天快黑了"));
        assertTrue(EnvironmentContextService.sensoryOf("day", "晴", null, null).contains("天气平稳"),
                "无任何标签时兜底「天气平稳」");
        assertTrue(EnvironmentContextService.sensoryOf("day", "晴", null, 22.0).contains("暖和"));
    }

    // ==================== Injected segment ====================

    @Test
    void injectionSegment_formats() {
        Long second = 10L * 30L * 86400L + 18L * 3600L;
        frameWeather("{\"主区域\":{\"condition\":\"小雪\",\"temperature\":-5,\"wind\":\"北风\"}}");

        String seg = service.injectionSegment(1L, second, 200);

        assertTrue(seg.startsWith("【Current environment】"), seg);
        assertTrue(seg.contains("冬日"), "含季节日时段: " + seg);
        assertTrue(seg.contains("feels like"), "含体感: " + seg);
        assertTrue(seg.contains("sunset"), "含日落: " + seg);
    }

    @Test
    void injectionSegment_noFrameStillReturns() {
        noFrame();
        String seg = service.injectionSegment(1L, 0L, 200);
        assertTrue(seg.startsWith("【Current environment】"), "无帧也应返回（季基准兜底）: " + seg);
    }

    // ==================== AI polish: asynchronous pre-generation, cache and budget ====================

    @Test
    void warmupPolish_cacheHitThenSourceAiCached() {
        frameWeather("{\"主区域\":{\"condition\":\"晴\",\"temperature\":20,\"wind\":\"东风\"}}");
        AiChatResult result = mock(AiChatResult.class);
        when(result.content()).thenReturn("春日暖阳照在青石板路上，柳枝轻摇，十分惬意。");
        when(aiChatGateway.chatCompletion(any(), any(), any(), any())).thenReturn(result);

        // Pre-generation tries each of the four phases in turn, and warmupPolish is called synchronously so the assertions can run right after
        service.warmupPolish(1L, 86400L);

        verify(aiChatGateway, times(4)).chatCompletion(any(), any(), any(), any());
        // A cache hit makes the read endpoint report source ai-cached
        EnvironmentContextVO vo = service.computeContext(1L, 86400L);
        assertEquals("ai-cached", vo.getSource());
        assertNotNull(vo.getDesc());
        assertEquals("春日暖阳照在青石板路上，柳枝轻摇，十分惬意。", vo.getDesc());
    }

    @Test
    void warmupPolish_aiFailureFallsBackTemplate() {
        frameWeather("{\"主区域\":{\"condition\":\"晴\",\"temperature\":20,\"wind\":\"东风\"}}");
        when(aiChatGateway.chatCompletion(any(), any(), any(), any()))
                .thenThrow(new RuntimeException("provider down"));

        service.warmupPolish(1L, 86400L);

        EnvironmentContextVO vo = service.computeContext(1L, 86400L);
        assertEquals("template", vo.getSource(), "AI 失败回退确定性模板");
        assertTrue(vo.getDesc().contains("春"), vo.getDesc());
    }

    @Test
    void warmupPolish_dailyBudgetExhaustedStops() {
        frameWeather("{\"主区域\":{\"condition\":\"晴\",\"temperature\":20,\"wind\":\"东风\"}}");
        props.setPolishDailyCap(2);
        AiChatResult result = mock(AiChatResult.class);
        when(result.content()).thenReturn("描写文本");
        when(aiChatGateway.chatCompletion(any(), any(), any(), any())).thenReturn(result);

        service.warmupPolish(1L, 86400L);
        // A budget of 2 permits only two calls, for morning and day, and the remaining phases are skipped
        verify(aiChatGateway, times(2)).chatCompletion(any(), any(), any(), any());
        // Polishing another day resets the budget
        service.warmupPolish(1L, 2L * 86400L);
        verify(aiChatGateway, times(4)).chatCompletion(any(), any(), any(), any());
    }

    @Test
    void warmupPolish_disabledNoAiCall() {
        props.setAiPolish(false);
        service.warmupAsync(1L, 86400L);
        service.warmupPolish(1L, 86400L);
        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
    }

    /** Batch 6 closeout: environment_desc belongs to the world perspective, so the AI polish request prepends segment 2D for the current world dynamics. */
    @Test
    void warmupPolish_aiRequestPrependsWorldDynamics() {
        frameWeather("{\"主区域\":{\"condition\":\"晴\",\"temperature\":20,\"wind\":\"东风\"}}");
        AiChatResult result = mock(AiChatResult.class);
        when(result.content()).thenReturn("春日暖阳照在青石板路上。");
        when(aiChatGateway.chatCompletion(any(), any(), any(), any())).thenReturn(result);
        com.holzyn.actor.shared.port.agent.AgentContextPort injector =
                mock(com.holzyn.actor.shared.port.agent.AgentContextPort.class);
        when(injector.worldContextPrefix(1L, null))
                .thenReturn("【World setting】青禾村\n\n【World now】\n世界历 0420年04月01日 · 春 · 天气晴");
        ReflectionTestUtils.setField(service, "agentContextPort", injector);

        service.warmupPolish(1L, 86400L);

        ArgumentCaptor<AiChatRequest> cap = ArgumentCaptor.forClass(AiChatRequest.class);
        verify(aiChatGateway, atLeastOnce()).chatCompletion(any(), any(), any(), cap.capture());
        // One polish per phase, morning, day, dusk and night, so every request must prepend segments 1A and 2D
        for (AiChatRequest req : cap.getAllValues()) {
            String userMsg = req.messages().get(1).content();
            assertTrue(userMsg.startsWith("【World setting】"), "environment_desc 必须前置 段1A【World setting】: " + userMsg);
            assertTrue(userMsg.contains("【World now】"), "应含段2D 当前世界动态: " + userMsg);
        }
    }

    @Test
    void computeContext_sunriseSunsetFilled() {
        Long second = 10L * 30L * 86400L + 12L * 3600L;
        noFrame();
        EnvironmentContextVO vo = service.computeContext(1L, second);
        assertNotNull(vo.getSunrise(), "应有日出");
        assertNotNull(vo.getSunset(), "应有日落");
        assertEquals("11", String.valueOf(vo.getMonth()));
        assertNotNull(vo.getColorTone());
    }

    @Test
    void computeContext_gameSecondNullUsesEnginePosition() {
        WorldClockService clock = mock(WorldClockService.class);
        when(clock.currentEngineGameSecond(1L)).thenReturn(5L * 30L * 86400L + 12L * 3600L);
        ReflectionTestUtils.setField(service, "worldClockService", clock);
        noFrame();

        EnvironmentContextVO vo = service.computeContext(1L, null);
        assertEquals(SeasonService.SUMMER, vo.getSeason(), "null=引擎推进位置");
        assertEquals(6, vo.getMonth());
    }

    // ====================.5 thin layer wiring: AI intensity tier for environment polish ====================

    /** Builds the AI intensity gate from a mocked engine row with a configurable tier and injects it into the service. */
    private void intensityGate(String level) {
        com.holzyn.actor.shared.port.world.WorldEngineConfigPort engineConfigPort =
                mock(com.holzyn.actor.shared.port.world.WorldEngineConfigPort.class);
        when(engineConfigPort.intensityOf(1L)).thenReturn(level);
        AiIntensityPort gate = new com.holzyn.actor.domain.agent.plugin.AiIntensityPortAdapter(
                new AiIntensityGate(engineConfigPort));
        ReflectionTestUtils.setField(service, "aiIntensityPort", gate);
    }

    @Test
    void warmupPolish_programmaticSkipsAiKeepsTemplate() {
        frameWeather("{\"主区域\":{\"condition\":\"晴\",\"temperature\":20,\"wind\":\"东风\"}}");
        intensityGate("programmatic");

        service.warmupAsync(1L, 86400L);
        service.warmupPolish(1L, 86400L);

        verify(aiChatGateway, never()).chatCompletion(any(), any(), any(), any());
        EnvironmentContextVO vo = service.computeContext(1L, 86400L);
        assertEquals("template", vo.getSource(), "programmatic 档零 AI：恒回退确定性模板");
    }

    @Test
    void warmupPolish_lightHalvesDailyCap() {
        frameWeather("{\"主区域\":{\"condition\":\"晴\",\"temperature\":20,\"wind\":\"东风\"}}");
        props.setPolishDailyCap(4); // light halves the cap to ceil(4 x 0.5) = 2
        intensityGate("light");
        AiChatResult result = mock(AiChatResult.class);
        when(result.content()).thenReturn("轻 AI 档润色文本");
        when(aiChatGateway.chatCompletion(any(), any(), any(), any())).thenReturn(result);

        service.warmupPolish(1L, 86400L);

        verify(aiChatGateway, times(2)).chatCompletion(any(), any(), any(), any());
    }

    @Test
    void warmupPolish_maxNoBudgetLimit() {
        frameWeather("{\"主区域\":{\"condition\":\"晴\",\"temperature\":20,\"wind\":\"东风\"}}");
        props.setPolishDailyCap(2); // max ignores the budget, so all four phases are polished
        intensityGate("max");
        AiChatResult result = mock(AiChatResult.class);
        when(result.content()).thenReturn("Max 档润色文本");
        when(aiChatGateway.chatCompletion(any(), any(), any(), any())).thenReturn(result);

        service.warmupPolish(1L, 86400L);

        verify(aiChatGateway, times(4)).chatCompletion(any(), any(), any(), any());
    }
}
