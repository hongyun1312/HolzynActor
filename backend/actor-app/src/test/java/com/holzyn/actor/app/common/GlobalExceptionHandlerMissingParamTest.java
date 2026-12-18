package com.holzyn.actor.app.common;

import com.holzyn.actor.shared.error.R;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.MissingServletRequestParameterException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A missing required request parameter is a caller mistake and must surface as 400, not 500.
 *
 * Before this mapping existed the request fell through to the generic Exception handler: the real run got a
 * 500 from {@code GET /api/debug/ai-calls/cache-by-game-day} only because the probe omitted projectId, and the same
 * mistake would have polluted the ERROR log for every required query parameter in the API.
 */
class GlobalExceptionHandlerMissingParamTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @DisplayName("缺少必填请求参数返回 400，错误体带参数名")
    void missingParameterBecomesBadRequest() {
        R<Void> r = handler.handleMissingParameter(
                new MissingServletRequestParameterException("projectId", "Long"));

        assertEquals(400, r.getCode(), "缺参应判为调用方错误");
        assertNotNull(r.getMessage(), "错误信息不能为空");
        assertTrue(r.getMessage().contains("projectId"), "错误信息应包含参数名");
    }
}
