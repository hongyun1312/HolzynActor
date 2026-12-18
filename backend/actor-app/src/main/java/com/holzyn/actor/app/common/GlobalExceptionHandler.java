/*
 * Copyright (c) 2026 HONGYUN
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 */

package com.holzyn.actor.app.common;

import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.error.ErrorResponse;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.AiCallException;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.http.ResponseEntity;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

/**
 * Global exception handler.
 *
 * Translates exceptions thrown by controllers into the unified R error envelope with an
 * ErrorResponse detail. Every externally reachable call path must end here, and no stack
 * trace is ever exposed to the frontend.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * Handles parameter validation failures raised by @Valid.
     *
     * Returns 400 with the offending field name and message in the error payload.
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> handleValidation(MethodArgumentNotValidException e) {
        FieldError fe = e.getBindingResult().getFieldError();
        String field = fe != null ? fe.getField() : "";
        String msg = fe != null ? fe.getField() + ": " + fe.getDefaultMessage() : "参数校验失败";
        String detail = fe != null ? fe.getDefaultMessage() : "请求参数不满足校验约束";
        log.warn("参数校验失败: {}", msg);
        return R.fail(400, msg, ErrorResponse.of(field, detail));
    }

    /**
     * Handles type mismatches in request parameters, such as a path or query parameter id
     * that arrives as the string "null".
     *
     * Such errors are reported as 400 instead of 500 so that parameter mistakes do not
     * flood the ERROR log.
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        String name = e.getName();
        String value = e.getValue() == null ? "null" : String.valueOf(e.getValue());
        String msg = "请求参数格式错误：参数 " + name + " 应为数字（收到：" + value + "）";
        log.warn("请求参数类型不匹配: {}", msg);
        return R.fail(400, msg, ErrorResponse.of(name, "参数类型不匹配"));
    }

    /**
     * Handles a required request parameter that never arrived.
     *
     * A missing parameter is a caller mistake, not a server fault: it is reported as 400 with the parameter name so
 * that debug endpoints stop filing 500s and flooding the ERROR log (found when the cache-by-game-day
     * probe omitted projectId).
     */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> handleMissingParameter(MissingServletRequestParameterException e) {
        String msg = "缺少必填请求参数：" + e.getParameterName();
        log.warn("缺少必填请求参数: {}", e.getParameterName());
        return R.fail(400, msg, ErrorResponse.of(e.getParameterName(), "参数不能为空"));
    }

    /**
     * Handles SSE request timeouts (AsyncRequestTimeoutException).
     *
     * A timeout is expected here because the frontend EventSource reconnects on its own.
     * The exchange is text/event-stream and has no JSON converter, so the error is handled
     * silently; otherwise it would fall through to the RuntimeException handler, which
     * would fail again while trying to write an R JSON body.
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void handleAsyncTimeout(AsyncRequestTimeoutException e) {
        log.info("SSE 流式请求超时（客户端可能已断开，前端将重连）");
    }

    /**
     * Handles an SSE client that disconnected (AsyncRequestNotUsableException).
     *
     * The frontend closes the EventSource when the user stops playback or leaves the page,
     * and the container reports it through this asynchronous error. The connection is gone
     * and the exchange is text/event-stream without a JSON converter, so the error is
     * handled silently; routing it to the generic handler would raise a second
     * "No converter for R" error and pollute the ERROR log.
     */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    public void handleAsyncNotUsable(AsyncRequestNotUsableException e) {
        log.info("SSE 客户端连接已断开（用户停止播放或离开页面）");
    }

    /** Handles an illegal argument by returning 400. */
    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public R<Void> handleIllegalArgument(IllegalArgumentException e) {
        log.warn("非法参数: {}", e.getMessage());
        return R.fail(400, "请求参数错误", ErrorResponse.of(e.getMessage()));
    }

    /** Handles a missing entity by returning 404. */
    @ExceptionHandler(EntityNotFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public R<Void> handleEntityNotFound(EntityNotFoundException e) {
        log.warn("实体未找到: {}", e.getMessage());
        return R.fail(404, "资源不存在", ErrorResponse.of(e.getMessage()));
    }



    /**
     * Handles business exceptions (BizException) with the status code carried by the
     * exception, defaulting to 400.
     */
    @ExceptionHandler(BizException.class)
    public ResponseEntity<R<Void>> handleBiz(BizException e) {
        log.warn("业务异常[{}]: {}", e.getCode(), e.getMessage());
        HttpStatus status = HttpStatus.resolve(e.getCode());
        if (status == null) status = HttpStatus.BAD_REQUEST;
        return ResponseEntity.status(status).body(R.fail(e.getCode(), e.getMessage(), ErrorResponse.of(e.getMessage())));
    }

    /**
     * Handles AI call failures (AiCallException) as a 400 business failure, covering cases
     * such as a missing API configuration or an invalid key.
     *
     * The payload carries the exception message, which is already written for the operator.
     */
    @ExceptionHandler(AiCallException.class)
    public R<Void> handleAiCall(AiCallException e) {
        log.warn("AI 调用失败: {}", e.getMessage());
        return R.fail(400, e.getMessage(), ErrorResponse.of(e.getMessage()));
    }


    /**
     * Handles a missing static resource or path, for example a frontend call to an
     * unimplemented /api/** placeholder endpoint.
     *
     * Rendered as 404 instead of 500 to keep the error log free of noise.
     */
    @ExceptionHandler(NoResourceFoundException.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public R<Void> handleNoResource(NoResourceFoundException e) {
        return R.fail(404, "接口不存在：" + e.getResourcePath(), ErrorResponse.of("NOT_FOUND"));
    }
    /**
     * Handles a world database that became unavailable because the world was unloaded while
     * the request was in flight.
     *
     * The response must be 503 rather than 500, because it carries the semantics of retry in
     * a moment and lets the frontend retry automatically, whereas 500 suggests the world
     * itself is broken. The request filter performs the same check at the entry point and
     * this handler covers the race in between.
     */
    @ExceptionHandler(com.holzyn.actor.domain.worldstore.WorldUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public R<Void> handleWorldUnavailable(com.holzyn.actor.domain.worldstore.WorldUnavailableException e) {
        log.warn("世界库暂不可用（可重试）: {}", e.getMessage());
        return R.fail(503, e.getMessage(), ErrorResponse.of("WORLD_UNAVAILABLE"));
    }

    /**
     * Handles any other runtime exception.
     *
     * Since V1.1.2-beta.1 the cause chain is searched for a BizException first. The world
     * write guard (GlobalMirrorWriteGuard) throws while Hibernate prepares the statement,
     * which normally happens during transaction commit (dirty-check flush), so Spring wraps
     * it in TransactionSystemException("Could not commit JPA transaction"). Without
     * unwrapping, users would only see "500 internal server error" and lose the message the
     * guard exists to deliver: global configuration may only be written in the catalog
     * database and the current context is a world context.
     */
    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<R<Void>> handleRuntime(RuntimeException e) {
        BizException biz = findBizException(e);
        if (biz != null) {
            return handleBiz(biz);
        }
        log.error("运行时异常: {}", e.getMessage(), e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(R.fail(500, "服务器内部错误", ErrorResponse.of(e.getMessage())));
    }

    /**
     * Walks the cause chain looking for a business exception, limited to eight levels to
     * guard against a pathological self-referencing chain. Returns null when none is found.
     */
    private static BizException findBizException(Throwable t) {
        Throwable cur = t;
        for (int depth = 0; cur != null && depth < 8; depth++) {
            if (cur instanceof BizException biz) {
                return biz;
            }
            cur = cur.getCause();
        }
        return null;
    }

    /**
     * Final fallback for exceptions not matched by any other handler, returning 500.
     */
    @ExceptionHandler(Exception.class)
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    public R<Void> handleException(Exception e) {
        log.error("未处理异常: {}", e.getMessage(), e);
        return R.fail(500, "服务器内部错误", ErrorResponse.of(e.getMessage()));
    }
}