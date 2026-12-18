package com.holzyn.actor.app.common;

import com.holzyn.actor.ai.langchain4j.DynamicEmbeddingModelFactory;
import com.holzyn.actor.ai.langchain4j.VectorStoreService;
import com.holzyn.actor.ai.spring.AiSpringChatGateway;
import com.holzyn.actor.ai.spring.DynamicChatModelFactory;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.ApplicationArguments;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit test of the Spring AI startup reporter, which prints the model cache and version banner at startup.
 * It covers the report in an injected state, where the run method must not throw while printing the banner and
 * the Spring AI and LangChain4j summaries, and version resolution, which must return a non-empty value taken
 * either from the implementation package or from the fallback constant.
 */
class SpringAiStartupReporterTest {

    /**
     * The run method completes normally with mocked dependencies and throws nothing.
     */
    @Test
    void runDoesNotThrowWithMockDependencies() {
        SpringAiStartupReporter reporter = new SpringAiStartupReporter(
                Mockito.mock(DynamicChatModelFactory.class),
                Mockito.mock(AiSpringChatGateway.class),
                Mockito.mock(DynamicEmbeddingModelFactory.class),
                Mockito.mock(VectorStoreService.class));
        assertDoesNotThrow(() -> reporter.run(Mockito.mock(ApplicationArguments.class)));
    }

    /**
     * Version resolution: the Spring AI fallback constant is non-empty and shaped like a release number.
     */
    @Test
    void springAiVersionResolutionReturnsNonEmpty() {
        assertFalse(SpringAiVersionReflect.version().isBlank(), "Spring AI 版本不应为空");
        assertTrue(SpringAiVersionReflect.version().matches("[0-9]+(\\.[0-9]+)+.*"),
                "Spring AI 版本应形如 2.0.1");
    }

    /**
     * Version resolution: the LangChain4j fallback constant is non-empty and shaped like a 1.x release.
     */
    @Test
    void langchain4jVersionResolutionReturnsNonEmpty() {
        assertFalse(LangChain4jVersionReflect.version().isBlank(), "LangChain4j 版本不应为空");
        assertTrue(LangChain4jVersionReflect.version().matches("[0-9]+(\\.[0-9]+)+.*"),
                "LangChain4j 版本应形如 1.19.0");
    }

    /** Calls the private static version resolver by reflection, a test-only helper that keeps the production surface unchanged. */
    private static final class SpringAiVersionReflect {
        static String version() {
            try {
                var m = SpringAiStartupReporter.class.getDeclaredMethod("resolveSpringAiVersion");
                m.setAccessible(true);
                return (String) m.invoke(null);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

    /** Calls the private static version resolver by reflection, a test-only helper that keeps the production surface unchanged. */
    private static final class LangChain4jVersionReflect {
        static String version() {
            try {
                var m = SpringAiStartupReporter.class.getDeclaredMethod("resolveLangChain4jVersion");
                m.setAccessible(true);
                return (String) m.invoke(null);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
    }
}
