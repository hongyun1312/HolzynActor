package com.holzyn.actor.domain.agent.roleplay;

import com.holzyn.actor.shared.port.dialogue.ConversationPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 会话回收（空转剧集/空会话）的事务边界。
 *
 * <p><b>为什么需要独立一层</b>：{@code ConversationPort.deleteConversation} 的三条删除
 * （消息 → 成员 → 会话）明确「端口实现不开事务、由调用方的事务包住」。而回收发生在
 * 群聊节拍流程的尾部——那条流程里有 AI 调用，按项目铁律不能加 {@code @Transactional}，
 * 于是回收实际跑在无事务上下文里，Spring Data 的 {@code deleteByConversationId} 直接抛
 * {@code No EntityManager with actual transaction available}，空会话回收静默失败
 * （实跑日志：{@code [无玩家群聊] 空转剧集会话回收失败}）。</p>
 *
 * <p>把「那三条删除」收进这个只有数据库写、没有任何 AI 调用的小方法，事务边界才既存在、
 * 又不违反「含 AI 调用的方法禁止 {@code @Transactional}」。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationCleanup {

    /** 会话契约（回收口径的唯一入口） */
    private final ConversationPort conversationPort;

    /**
     * 回收一个会话（连同其消息与成员关系）。
     *
     * @param conversationId 会话主键
     */
    @Transactional
    public void recycle(long conversationId) {
        conversationPort.deleteConversation(conversationId);
        log.debug("[无玩家群聊] 会话回收事务已提交: conv={}", conversationId);
    }
}
