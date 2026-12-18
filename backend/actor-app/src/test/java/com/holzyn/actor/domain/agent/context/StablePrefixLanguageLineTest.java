package com.holzyn.actor.domain.agent.context;

import com.holzyn.actor.shared.dto.world.WorldSettingView;
import com.holzyn.actor.shared.port.worldgen.WorldSeedPort;
import com.holzyn.actor.shared.view.ContentLanguage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Guards the single-point output-language declaration (design A4).
 *
 * The language is declared exactly once, as the second line of the stable block, in English
 * regardless of the language it names. Two failure modes are worth a test rather than a review:
 * declaring it twice (the prefix would diverge and every parser downstream pays for it) and
 * caching it (a world switched from Chinese to English would keep emitting the old declaration).
 */
class StablePrefixLanguageLineTest {

    private AiContextInjector injector;
    private WorldSeedPort seedPort;

    @BeforeEach
    void setUp() {
        injector = new AiContextInjector(400, 300, 3);
        seedPort = mock(WorldSeedPort.class);
        ReflectionTestUtils.setField(injector, "worldSeedPort", seedPort);
        // Built by hand, a @Value boolean defaults to false, which would drop the world body; production is on.
        ReflectionTestUtils.setField(injector, "stablePrefixEnabled", true);
    }

    @Test
    void languageIsDeclaredOnceRightAfterTheStableHeader() {
        when(seedPort.latestSetting(1L)).thenReturn(setting("en-US"));

        String prefix = injector.stablePrefix(1L);

        assertTrue(prefix.startsWith("—— Stable context for this world"), prefix);
        assertEquals(1, countOccurrences(prefix, "Output language:"),
                "语言声明只允许出现一次（设计 A4）: " + prefix);
        String[] lines = prefix.split("\n");
        assertTrue(lines[1].startsWith("Output language: English."),
                "语言声明必须是常驻头的第二行: " + prefix);
    }

    @Test
    void declaredLineIsTheSharedCanonicalSentence() {
        when(seedPort.latestSetting(9L)).thenReturn(setting("en-US"));

        String prefix = injector.stablePrefix(9L);

        // The gateway and the prefix-skipping persona builder both read this one method; a copy
        // pasted into either call site would silently diverge on the next wording change.
        assertTrue(prefix.contains(ContentLanguage.EN_US.promptDirective()),
                "常驻头必须逐字使用 ContentLanguage.promptDirective(): " + prefix);
    }

    @Test
    void chineseWorldDeclaresChinese() {
        when(seedPort.latestSetting(2L)).thenReturn(setting("zh-CN"));

        String prefix = injector.stablePrefix(2L);

        assertTrue(prefix.contains("Output language: " + ContentLanguage.ZH_CN.promptLabel() + "."), prefix);
    }

    @Test
    void switchingLanguageTakesEffectOnTheNextCall() {
        when(seedPort.latestSetting(3L)).thenReturn(setting("zh-CN"));
        assertTrue(injector.stablePrefix(3L).contains(ContentLanguage.ZH_CN.promptLabel()));

        when(seedPort.latestSetting(3L)).thenReturn(setting("en-US"));

        String switched = injector.stablePrefix(3L);
        assertTrue(switched.contains("Output language: English."), "改语言不应等缓存过期: " + switched);
        assertTrue(!switched.contains(ContentLanguage.ZH_CN.promptLabel()), switched);
    }

    @Test
    void worldWithoutSettingDeclaresNothing() {
        when(seedPort.latestSetting(4L)).thenReturn(null);

        assertEquals("", injector.stablePrefix(4L));
    }

    private static WorldSettingView setting(String language) {
        return new WorldSettingView(null, 1L, 1, "青禾村志", "乡土奇幻", null,
                ContentLanguage.ofCode(language).code(), "架空古代",
                "青禾村四面环山，村西有溪，村东为梯田。", null, null, null, null, null,
                null, null, null, null, null, null);
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int from = text.indexOf(needle);
        while (from >= 0) {
            count++;
            from = text.indexOf(needle, from + needle.length());
        }
        return count;
    }
}
