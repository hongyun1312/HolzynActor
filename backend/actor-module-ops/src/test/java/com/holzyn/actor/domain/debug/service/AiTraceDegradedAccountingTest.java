package com.holzyn.actor.domain.debug.service;

import com.holzyn.actor.domain.ops.plugin.AiTraceHandleAdapter;
import com.holzyn.actor.shared.error.AiCallException;
import com.holzyn.actor.shared.error.AiGateDegradedException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 降级与失败的记账区分（D6）。
 *
 * <p>背景：并发闸门排队超时、熔断开路、网关限流排队这三种情况<b>一个字节都没发给供应商</b>，
 * 是本地护栏按设计生效，却被 {@code markFailure} 一律记成 {@code status='failed'}。
 * 实测世界 B/B+ 中这类记录占全部失败记录的 90%（252/280、93/103），把「AI 失败率 ≤1%」
 * 这条硬红线压成假红，也让真正需要盯的上游 5xx 淹没在噪声里。</p>
 *
 * <p>本用例锁住两条口径：护栏拦下的记 {@code degraded}（保留原因），上游真失败仍是 {@code failed}。</p>
 */
class AiTraceDegradedAccountingTest {

    @Test
    @DisplayName("闸门排队超时 → degraded（保留 error_message，不冒充失败）")
    void gateRejectionIsRecordedAsDegraded() {
        AiCallTrace trace = new AiCallTrace("action", 3L);
        fixProjectId(trace);
        AiTraceHandleAdapter handle = new AiTraceHandleAdapter(trace);

        handle.markFailure(new AiGateDegradedException(
                "决策模型并发闸门排队超时（降级，不重试）：scene=action 在途上限=4"));

        assertTrue(trace.isDegraded(), "护栏拦下的调用必须标降级");
        assertTrue(trace.getErrorMessage().contains("排队超时"),
                "降级也要留原因，否则「这小时为什么没决策」变黑洞：" + trace.getErrorMessage());
        // 落库口径：degraded 覆盖 status（toEntity 里 degraded 优先），实跑统计按此列分组
        assertEquals("failed", trace.getStatus(), "markFailure 仍写 failed，最终由 degraded 标记覆盖");
    }

    @Test
    @DisplayName("上游真失败（HTTP 500/超时）仍是 failed，不被误降级")
    void realProviderFailureStaysFailed() {
        AiCallTrace trace = new AiCallTrace("action", 3L);
        fixProjectId(trace);
        AiTraceHandleAdapter handle = new AiTraceHandleAdapter(trace);

        handle.markFailure(new AiCallException("调用模型失败：HTTP 500"));

        assertFalse(trace.isDegraded(), "上游挂掉不能算降级");
        assertEquals("failed", trace.getStatus());
    }

    /** trace 的 projectId 由 begin 时传入；本用例只关心状态口径，缺失不影响断言。 */
    private static void fixProjectId(AiCallTrace trace) {
        try {
            java.lang.reflect.Field f = AiCallTrace.class.getDeclaredField("projectId");
            f.setAccessible(true);
            f.set(trace, 1L);
        } catch (Exception ignored) {
            // 字段改名不影响本用例的断言目标
        }
    }
}
