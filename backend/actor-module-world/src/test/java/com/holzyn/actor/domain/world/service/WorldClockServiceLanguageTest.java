package com.holzyn.actor.domain.world.service;

import com.holzyn.actor.domain.world.entity.ActorWorldSetting;
import com.holzyn.actor.domain.world.repository.ActorWorldClockRepository;
import com.holzyn.actor.domain.world.repository.ActorWorldSettingRepository;
import com.holzyn.actor.shared.port.project.ProjectPort;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

/**
 * The calendar name and the clock text follow the world's own content language.
 *
 * <p>These are the two strings an English world used to render with a Chinese calendar suffix, so the
 * assertions pin both directions: English output carries no CJK, Chinese output is unchanged.</p>
 */
class WorldClockServiceLanguageTest {

    private static final long PROJECT_ID = 3L;

    private final ActorWorldSettingRepository settingRepository =
            Mockito.mock(ActorWorldSettingRepository.class);

    private final WorldClockService service = new WorldClockService(
            Mockito.mock(ActorWorldClockRepository.class),
            Mockito.mock(ProjectPort.class),
            settingRepository);

    /** English world: the suffix becomes " calendar" and the whole clock text is CJK free. */
    @Test
    void englishWorldRendersEnglishCalendarAndClockText() {
        when(settingRepository.findTopByProjectIdOrderByVersionDesc(PROJECT_ID))
                .thenReturn(Optional.of(setting("Saltmere", "en-US")));

        assertEquals("Saltmere calendar", service.calendarNameOf(PROJECT_ID));

        String text = service.gameTimeTextOf(PROJECT_ID, 42L);
        assertTrue(text.contains("Saltmere calendar"), "英文历法名进入时钟文本：" + text);
        assertFalse(hasCjk(text), "英文世界的时钟文本不得含 CJK：" + text);
    }

    /** Chinese world: byte-identical to the historical wording, which is the zero-regression claim. */
    @Test
    void chineseWorldKeepsChineseCalendar() {
        when(settingRepository.findTopByProjectIdOrderByVersionDesc(PROJECT_ID))
                .thenReturn(Optional.of(setting("暖绒市", "zh-CN")));

        assertEquals("暖绒市历", service.calendarNameOf(PROJECT_ID));
        assertTrue(service.gameTimeTextOf(PROJECT_ID, 42L).contains("暖绒市历"));
    }

    /** A world with no setting row falls back to the default calendar per language, never to null. */
    @Test
    void missingSettingFallsBackPerLanguage() {
        when(settingRepository.findTopByProjectIdOrderByVersionDesc(PROJECT_ID))
                .thenReturn(Optional.empty());

        assertEquals("世界历", service.calendarNameOf(PROJECT_ID));
        assertEquals("World calendar",
                service.calendarNameOf(PROJECT_ID, com.holzyn.actor.shared.view.ContentLanguage.EN_US));
    }

    /** Builds a setting row with the two columns that drive the rendering. */
    private static ActorWorldSetting setting(String name, String language) {
        ActorWorldSetting ws = new ActorWorldSetting();
        ws.setProjectId(PROJECT_ID);
        ws.setName(name);
        ws.setContentLanguage(language);
        return ws;
    }

    /** True when the text contains any CJK ideograph. */
    private static boolean hasCjk(String text) {
        return text != null && text.chars().anyMatch(c -> c >= 0x2E80);
    }
}
