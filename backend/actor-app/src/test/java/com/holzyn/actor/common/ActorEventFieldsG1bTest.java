package com.holzyn.actor.app.common;

import com.holzyn.actor.domain.world.event.ActorEventFields;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Convergence test of the actor event field contract, where the external value changed from crowd to common.
 * It verifies that the event bus allow list accepts both common, the value written by new code, and crowd, the
 * historical value, and that normalisation does not misclassify either as event or manual. That is the baseline
 * that keeps the resident activity timeline band and the sandbox rendering from silently landing in the wrong
 * band.
 * The class belongs to the common test module.
 */
class ActorEventFieldsG1bTest {

    @Test
    @DisplayName("kind 归一化：common 与 crowd 都在白名单内（新值可用、历史值兼容）")
    void kindWhitelistAcceptsBoth() {
        assertEquals("common", ActorEventFields.normalizeKind("common"));
        assertEquals("crowd", ActorEventFields.normalizeKind("crowd"));
        assertEquals("common", ActorEventFields.normalizeKind("COMMON"));
    }

    @Test
    @DisplayName("source 归一化：common 与 crowd 都在白名单内")
    void sourceWhitelistAcceptsBoth() {
        assertEquals("common", ActorEventFields.normalizeSource("common"));
        assertEquals("crowd", ActorEventFields.normalizeSource("crowd"));
    }

    @Test
    @DisplayName("非法值仍回退安全缺省（白名单新增不破坏失败安全方向）")
    void illegalStillFallsBack() {
        assertEquals("event", ActorEventFields.normalizeKind("whatever"));
        assertEquals("manual", ActorEventFields.normalizeSource("whatever"));
    }
}
