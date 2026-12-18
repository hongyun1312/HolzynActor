package com.holzyn.actor.domain.agent.memory;

import com.holzyn.actor.domain.memory.service.AgentMemoryService;
import com.holzyn.actor.domain.agent.event.WorldEventBus;
import com.holzyn.actor.domain.world.entity.ActorEvent;
import com.holzyn.actor.shared.dto.memory.MemoryWrite;
import com.holzyn.actor.shared.port.memory.MemoryPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests for AgentMemoryEventSubscriber, covering F5, turning events into experience memories, and F18, the
 * project-level chronicle, in the same package as the implementation, domain/agent/memory.
 *
 * It verifies both deposition channels of the event bus subscriber. The first is participant experience memories, used
 * when visibility is private or location and characterIds are present, following the event importance and skipping
 * action and evolution events so that the direct writers are not duplicated. The second is the project-level chronicle,
 * where kind=world or evolution with importance at or above the threshold writes characterId=null. It also verifies
 * that a disabled switch deposits nothing, and the text formatting.
 *
 * The test points follow section 7.5 of the closed-loop evaluation: event memory deduplication, which
 * AgentMemoryService guarantees and which is checked here only for its trigger condition, the trigger threshold,
 * skipping the direct writers, and writing the chronicle.
 */
class AgentMemoryEventSubscriberTest {

    private WorldEventBus worldEventBus;
    private AgentMemoryService agentMemoryService;
    private AgentMemoryEventSubscriber subscriber;

    @BeforeEach
    void setUp() {
        worldEventBus = Mockito.mock(WorldEventBus.class);
        agentMemoryService = Mockito.mock(AgentMemoryService.class);
        // Since the subscriber only knows MemoryPort, so the real bridge wraps the mock and every assertion about
        // which AgentMemoryService method is reached and with which arguments stays as it was, which also proves the
        // bridge forwards one to one instead of rewriting anything.
        MemoryPort bridged = new com.holzyn.actor.app.wiring.LegacyMemoryPortAdapter(agentMemoryService);
        subscriber = new AgentMemoryEventSubscriber(worldEventBus, bridged);
        ReflectionTestUtils.setField(subscriber, "recordEvents", true);
        ReflectionTestUtils.setField(subscriber, "eventImportanceThreshold", 2);
        ReflectionTestUtils.setField(subscriber, "projectEventImportanceThreshold", 4);
    }

    // ==================== Participant experience memories (F5) ====================

    /**
     * Location visibility, participant character refs and sufficient importance make the subscriber write an
     * observation experience for every participant.
     */
    @Test
    void locationEventWritesParticipantExperiences() {
        ActorEvent e = event(1L, "crowd", "crowd", "location", "special:3,crowd:12", 3);
        e.setTitle("集市争执");
        e.setContent("集市争执的起因是货物价格，围观者散去后议论纷纷。");

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, times(2)).recordObservation(eq(100L), anyString(), anyString(), eq(3));
        verify(agentMemoryService).recordObservation(100L, "special:3",
                "【Experience】集市争执: 集市争执的起因是货物价格，围观者散去后议论纷纷。", 3);
        verify(agentMemoryService).recordObservation(100L, "crowd:12",
                "【Experience】集市争执: 集市争执的起因是货物价格，围观者散去后议论纷纷。", 3);
    }

    /**
     * Private visibility with participating characters writes experiences only for the participants, because perception
     * is not omniscience and the experience stays private to them.
     */
    @Test
    void privateEventWritesOnlyParticipants() {
        ActorEvent e = event(1L, "event", "ai", "private", "special:7", 3);
        e.setTitle("密谈");
        e.setContent("深夜密谈达成了口头约定。");

        subscriber.onEvent(e.toView());

        verify(agentMemoryService).recordObservation(100L, "special:7",
                "【Experience】密谈: 深夜密谈达成了口头约定。", 3);
    }

    /**
     * A global event writes no per-character experience, since the project-level chronicle covers it.
     */
    @Test
    void globalEventDoesNotWriteParticipantExperiences() {
        ActorEvent e = event(1L, "world", "engine", "global", "special:3", 4);
        e.setTitle("战争爆发");

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, never()).recordObservation(anyLong(), anyString(), anyString(), anyInt());
        // A major global world event still writes the project-level chronicle.
        verify(agentMemoryService).recordProjectMemory(eq(100L), anyString(), eq(4));
    }

    /**
     * An action event writes no participant experience, because ActionEngine.execute already writes it directly and
     * doing it again would duplicate the deposition.
     */
    @Test
    void actionEventSkippedForParticipantExperience() {
        ActorEvent e = event(1L, "action", "action", "location", "special:3", 4);
        e.setTitle("张三：前往市场");

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, never()).recordObservation(anyLong(), anyString(), anyString(), anyInt());
        verify(agentMemoryService, never()).recordProjectMemory(anyLong(), anyString(), anyInt());
    }

    /**
     * An evolution event writes no participant experience, because WorldEvolutionService.finish already writes the
     * fact for the affected character, but it does write the project-level chronicle (F18).
     */
    @Test
    void evolutionEventSkipsExperienceButWritesChronicle() {
        ActorEvent e = event(1L, "evolution", "evolution", "global", "special:3", 4);
        e.setTitle("深夜咖啡馆里的密谈");
        e.setContent("密谈后三人分道扬镳，各自踏上归途。");

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, never()).recordObservation(anyLong(), anyString(), anyString(), anyInt());
        verify(agentMemoryService).recordProjectMemory(100L,
                "深夜咖啡馆里的密谈: 密谈后三人分道扬镳，各自踏上归途。", 4);
    }

    /**
     * A low-importance event, below the threshold of 2, writes no participant experience.
     */
    @Test
    void lowImportanceEventSkippedForExperience() {
        ActorEvent e = event(1L, "event", "ai", "location", "special:3", 1);
        e.setTitle("寻常琐事");

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, never()).recordObservation(anyLong(), anyString(), anyString(), anyInt());
    }

    // ==================== Project-level chronicle (F18) ====================

    /**
     * A major world event, kind=world with importance at least 4, writes the project-level chronicle with
     * characterId=null, which fixes C-4.
     */
    @Test
    void majorWorldEventWritesProjectChronicle() {
        ActorEvent e = event(1L, "world", "engine", "global", null, 4);
        e.setTitle("第3日：城东集市异动");
        e.setContent("第3日：城东集市异动——商旅传闻有异常动静，城防加强了巡查，街巷议论纷纷。");

        subscriber.onEvent(e.toView());

        verify(agentMemoryService).recordProjectMemory(100L,
                "第3日：城东集市异动——商旅传闻有异常动静，城防加强了巡查，街巷议论纷纷。", 4);
    }

    /**
     * A world event with insufficient importance, below 4, writes no project-level chronicle.
     */
    @Test
    void lowImportanceWorldEventSkipsChronicle() {
        ActorEvent e = event(1L, "world", "engine", "global", null, 3);

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, never()).recordProjectMemory(anyLong(), anyString(), anyInt());
    }

    /**
     * A category other than world or evolution writes no project-level chronicle even when the importance is high
     * enough, because the chronicle records only major world events.
     */
    @Test
    void nonWorldKindSkipsChronicle() {
        ActorEvent e = event(1L, "manual", "manual", "global", null, 5);

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, never()).recordProjectMemory(anyLong(), anyString(), anyInt());
    }

    // ==================== Switch and fault tolerance ====================

    /**
 * With record-events=false no event deposits any memory, which is the behaviour before.
     */
    @Test
    void recordEventsDisabledSkipsEverything() {
        ReflectionTestUtils.setField(subscriber, "recordEvents", false);
        ActorEvent e = event(1L, "world", "engine", "global", null, 5);

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, never()).recordObservation(anyLong(), anyString(), anyString(), anyInt());
        verify(agentMemoryService, never()).recordProjectMemory(anyLong(), anyString(), anyInt());
    }

    /**
     * A null event or an event without a projectId is skipped safely, which is the exception isolation of the
     * subscriber.
     */
    @Test
    void nullEventSkippedSafely() {
        subscriber.onEvent(null);
        ActorEvent e = new ActorEvent();
        e.setProjectId(null);
        subscriber.onEvent(e.toView());
        verify(agentMemoryService, never()).recordObservation(anyLong(), anyString(), anyString(), anyInt());
        verify(agentMemoryService, never()).recordProjectMemory(anyLong(), anyString(), anyInt());
    }

    /**
     * A location event without participating characters writes no participant experience, since nobody is involved.
     */
    @Test
    void eventWithoutParticipantsSkipsExperience() {
        ActorEvent e = event(1L, "event", "ai", "location", null, 3);
        e.setTitle("无主事件");

        subscriber.onEvent(e.toView());

        verify(agentMemoryService, never()).recordObservation(anyLong(), anyString(), anyString(), anyInt());
    }

    // ==================== Text formatting ====================

    /**
     * Experience text reads as the event experience header followed by the title and the first line of the content,
     * while chronicle text reads as the title followed by the content, and the title is not repeated when the content
     * already starts with it.
     */
    @Test
    void textFormatting() {
        ActorEvent e = event(1L, "world", "engine", "global", null, 4);
        e.setTitle("异动");
        e.setContent("异动——商旅传闻四起。\n第二行");

        assertEquals("【Experience】异动: 异动——商旅传闻四起。",
                AgentMemoryEventSubscriber.experienceText(e.toView()));
        assertEquals("异动——商旅传闻四起。\n第二行",
                AgentMemoryEventSubscriber.chronicleText(e.toView()), "内容已含标题不重复拼接");

        ActorEvent noTitle = event(2L, "world", "engine", "global", null, 4);
        noTitle.setTitle("");
        noTitle.setContent("只有内容");
        assertTrue(AgentMemoryEventSubscriber.experienceText(noTitle.toView()).startsWith("【Experience】Event: "));
        assertEquals("world event: 只有内容", AgentMemoryEventSubscriber.chronicleText(noTitle.toView()),
                "无标题时回退通用前缀");
    }

    // ==================== Contract path () ====================

    /**
 * Since the subscriber knows only MemoryPort, and both deposition channels must hand it a contract DTO.
     *
     * This case pins three things: the experience writes a characterRef, the chronicle writes null, which is the
     * project-level branch and differs from an empty string, and the source is marked as event. Any casual
     * "optimisation", such as prepending a prefix, changing the importance or turning the project level into an empty
     * string, makes it fail.
     */
    @Test
    void 装配契约后写入走MemoryPort而不是遗留服务() {
        MemoryPort port = Mockito.mock(MemoryPort.class);
        AgentMemoryEventSubscriber portSubscriber = new AgentMemoryEventSubscriber(worldEventBus, port);
        ReflectionTestUtils.setField(portSubscriber, "recordEvents", true);
        ReflectionTestUtils.setField(portSubscriber, "eventImportanceThreshold", 2);
        ReflectionTestUtils.setField(portSubscriber, "projectEventImportanceThreshold", 4);

        ActorEvent experience = event(1L, "crowd", "crowd", "location", "special:3", 3);
        experience.setTitle("集市争执");
        experience.setContent("围观者散去后议论纷纷。");
        portSubscriber.onEvent(experience.toView());

        ActorEvent chronicle = event(2L, "world", "engine", "global", "special:3", 5);
        chronicle.setTitle("战争爆发");
        chronicle.setContent("边境燃起烽火。");
        portSubscriber.onEvent(chronicle.toView());

        ArgumentCaptor<MemoryWrite> captor = ArgumentCaptor.forClass(MemoryWrite.class);
        verify(port, times(2)).recordObservation(captor.capture());
        MemoryWrite experienceWrite = captor.getAllValues().get(0);
        MemoryWrite chronicleWrite = captor.getAllValues().get(1);

        assertEquals(100L, experienceWrite.projectId());
        assertEquals("special:3", experienceWrite.characterRef());
        assertEquals(3, experienceWrite.importance());
        assertEquals("event", experienceWrite.source());
        assertTrue(experienceWrite.content().startsWith("【Experience】集市争执"));

        assertEquals(100L, chronicleWrite.projectId());
        assertEquals(null, chronicleWrite.characterRef(), "项目级大事记必须用 null 表示（空串是另一条分支）");
        assertEquals(5, chronicleWrite.importance());
        assertTrue(chronicleWrite.content().startsWith("战争爆发"));

        verifyNoInteractions(agentMemoryService);
    }

    /** Builds an event entity. */
    private ActorEvent event(long id, String kind, String source, String visibility, String characterIds, int importance) {
        ActorEvent e = new ActorEvent();
        e.setId(id);
        e.setProjectId(100L);
        e.setKind(kind);
        e.setSource(source);
        e.setVisibility(visibility);
        e.setCharacterIds(characterIds);
        e.setImportance(importance);
        return e;
    }
}
