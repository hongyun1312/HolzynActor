package com.holzyn.actor.app.common;

import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.error.PageResult;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Contract test of the unified response type and the paged result, matching the contracts of the shared module.
 * It loads no Spring context and therefore depends on no database.
 * The class belongs to the contract tests of the test module.
 */
class HolzynActorContractTest {

    /**
     * Success contract: code 200, message ok, the data passed through, and no error.
     */
    @Test
    void okResponseContract() {
        R<String> r = R.ok("hello");
        assertEquals(200, r.getCode());
        assertEquals("ok", r.getMessage());
        assertEquals("hello", r.getData());
        assertNull(r.getError());
    }

    /**
     * Failure contract: the error code and message are correct and the data is null.
     */
    @Test
    void failResponseContract() {
        R<Void> r = R.fail(400, "请求参数错误");
        assertEquals(400, r.getCode());
        assertEquals("请求参数错误", r.getMessage());
        assertNull(r.getData());
    }

    /**
     * Paging contract: the page count rounds up and the fields match the shared contract.
     */
    @Test
    void pageResultContract() {
        PageResult<String> p = PageResult.of(List.of("a", "b"), 5, 1, 2);
        assertEquals(2, p.getList().size());
        assertEquals(5, p.getTotal());
        assertEquals(1, p.getPage());
        assertEquals(2, p.getSize());
        assertEquals(3, p.getTotalPages());
    }
}