package com.holzyn.actor.domain.conversation.service;

import com.holzyn.actor.shared.dto.character.CharacterProfileView;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.CharacterQueryPort;
import com.holzyn.actor.domain.conversation.dto.ConversationDTO;
import com.holzyn.actor.domain.dialogue.entity.ActorConversation;
import com.holzyn.actor.domain.dialogue.entity.ActorConversationMember;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationMemberRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorConversationRepository;
import com.holzyn.actor.domain.dialogue.repository.ActorMessageRepository;
import com.holzyn.actor.domain.conversation.vo.ConversationVO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import com.holzyn.actor.domain.conversation.service.ConversationService;

/**
 * ConversationService （F4 普通 NPC 参与通道）单元测试（domain/conversation/service）。
 * <p>职责：验证会话创建支持统一成员引用 memberRefs——{@code npc:{id}} 单前缀（G1a：不再编码类型），
 * 类型取 {@code actor_profile.type}：special → member_type=special；common（历史 crowd）→ member_type=common
 * + member_name 快照；越权/不存在校验；characterIds 兼容。</p>
 * <p><b></b>：夹具从 {@code ActorCharacter} 实体换成契约投影
 * {@link CharacterProfileView}——被测类不再持有实体仓储，测试也跟着只声明「P01 会回什么」。
 * 桩要打两个方法：{@code existsActive}（存在+归属+未软删的判定）与 {@code profileInProject}（取档案）。</p>
 */
class ConversationServiceCrowdTest {

    private ActorConversationRepository conversationRepository;
    private ActorConversationMemberRepository memberRepository;
    /** 项目归属校验换 P17 契约（原 {@code ActorProjectRepository}） */
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;
    private CharacterQueryPort characterQueryPort;
    /** 当前用户换 P16 契约（原 {@code CurrentUserProvider}） */
    private com.holzyn.actor.shared.port.IdentityPort identityPort;
    private ConversationService service;

    @BeforeEach
    void setUp() {
        conversationRepository = Mockito.mock(ActorConversationRepository.class);
        memberRepository = Mockito.mock(ActorConversationMemberRepository.class);
        projectPort = Mockito.mock(com.holzyn.actor.shared.port.project.ProjectPort.class);
        characterQueryPort = Mockito.mock(CharacterQueryPort.class);
        identityPort = Mockito.mock(com.holzyn.actor.shared.port.IdentityPort.class);
        ActorMessageRepository messageRepository = Mockito.mock(ActorMessageRepository.class);
        when(identityPort.currentUserId()).thenReturn(1L);
        service = new ConversationService(conversationRepository, memberRepository, projectPort,
                characterQueryPort, messageRepository, identityPort);
        when(conversationRepository.save(any(ActorConversation.class))).thenAnswer(inv -> {
            ActorConversation c = inv.getArgument(0);
            c.setId(9L);
            return c;
        });
        when(memberRepository.save(any(ActorConversationMember.class))).thenAnswer(inv -> {
            ActorConversationMember m = inv.getArgument(0);
            savedMembers.add(m); // 收集保存的成员供 detailVO 组装断言（findByConversationId 基于此）
            return m;
        });
        // detailVO 组装：会话成员（含 member_type/name）
        when(memberRepository.findActiveByConversationId(9L)).thenAnswer(inv ->
                ((List<ActorConversationMember>) savedMembers).stream().toList());
    }

    private final java.util.List<ActorConversationMember> savedMembers = new java.util.ArrayList<>();

    /** 角色档案投影夹具（只填本用例关心的列，其余留空）。 */
    private static CharacterProfileView profile(long id, String name, String type, Long projectId) {
        return new CharacterProfileView(id, name, null, null, null, null, null, null, null,
                false, null, null, type, null, null, null, null, null, false, false, projectId);
    }

    /** 让 P01 认为「这个角色存在、属于该项目、未软删」。 */
    private void givenActive(long id, String name, String type) {
        when(characterQueryPort.existsActive(id, 100L)).thenReturn(true);
        when(characterQueryPort.profileInProject(id, 100L)).thenReturn(profile(id, name, type, 100L));
    }

    /**
     * create 支持 memberRefs 混搭：{@code npc:3}（special）+ {@code npc:12}（common）→ 成员类型化落库。
     */
    @Test
    void createWithMemberRefsMixesSpecialAndCrowd() {
        when(projectPort.existsForUser(100L, 1L)).thenReturn(true);
        givenActive(3L, "玄铁", "special");
        // G1a：单表后成员校验只查 actor_profile；行内 type 决定 member_type 与名称快照
        givenActive(12L, "林小满", "common");

        ConversationVO vo = service.create(100L, new ConversationDTO("group", "测试",
                null, List.of("npc:3", "npc:12"), null, null));

        assertEquals(2, savedMembers.size(), "两个成员落库");
        ActorConversationMember special = savedMembers.get(0);
        assertEquals("special", special.getMemberType());
        assertEquals(Long.valueOf(3L), special.getCharacterId());
        ActorConversationMember crowd = savedMembers.get(1);
        assertEquals("common", crowd.getMemberType(), "G1a：DB 列 member_type 写 common（历史值 crowd 由 NpcRefs 归一）");
        assertEquals(Long.valueOf(12L), crowd.getCharacterId());
        assertEquals("林小满", crowd.getMemberName(), "普通 NPC 名称快照");
        // VO 成员详情
        assertEquals(2, vo.members().size());
        assertEquals("common", vo.members().get(1).memberType());
        assertEquals("林小满", vo.members().get(1).memberName());
        assertNull(special.getMemberName(), "特殊角色名称由角色表解析（快照可空）");
    }

    /**
     * 普通型成员不属于该项目/不存在 → 拒绝创建（越权 404 语义；G1a 统一提示文案）。
     */
    @Test
    void createRejectsCrowdNotInProject() {
        when(projectPort.existsForUser(100L, 1L)).thenReturn(true);
        when(characterQueryPort.existsActive(12L, 100L)).thenReturn(false);

        BizException e = assertThrows(BizException.class, () ->
                service.create(100L, new ConversationDTO("single", null,
                        null, List.of("npc:12"), null, null)));
        assertTrue(e.getMessage().contains("NPC 不存在"), "应提示 NPC 不存在或不属于该项目");
    }

    /**
     * 特殊型成员不属于该项目 → 拒绝创建（G1a 单表后与普通型同一提示文案）。
     */
    @Test
    void createRejectsSpecialNotInProject() {
        when(projectPort.existsForUser(100L, 1L)).thenReturn(true);
        when(characterQueryPort.existsActive(99L, 100L)).thenReturn(false);

        BizException e = assertThrows(BizException.class, () ->
                service.create(100L, new ConversationDTO("single", null,
                        null, List.of("npc:99"), null, null)));
        assertTrue(e.getMessage().contains("NPC 不存在"), "应提示 NPC 不存在或不属于该项目");
    }

    /**
     * characterIds 兼容旧调用（无 memberRefs）：按 actor_profile.type 落类型（夹具为 special）。
     */
    @Test
    void createWithCharacterIdsFallsBackToSpecial() {
        when(projectPort.existsForUser(100L, 1L)).thenReturn(true);
        givenActive(3L, "玄铁", "special");

        ConversationVO vo = service.create(100L, new ConversationDTO("single", null,
                List.of(3L), null, null, null));

        assertEquals(1, savedMembers.size());
        assertEquals("special", savedMembers.get(0).getMemberType(), "characterIds 兼容=special");
        assertEquals(Long.valueOf(3L), savedMembers.get(0).getCharacterId());
    }
}
