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

package com.holzyn.actor.domain.companion.space;

import com.holzyn.actor.domain.companion.bond.CompanionBondService;
import com.holzyn.actor.domain.companion.entity.CompanionProfile;
import com.holzyn.actor.domain.companion.entity.CompanionSchedule;
import com.holzyn.actor.domain.companion.entity.CompanionState;
import com.holzyn.actor.domain.companion.persona.CompanionTemplateCatalog;
import com.holzyn.actor.domain.companion.plugin.CompanionPluginSettings;
import com.holzyn.actor.domain.companion.repository.CompanionProfileRepository;
import com.holzyn.actor.domain.companion.repository.CompanionScheduleRepository;
import com.holzyn.actor.domain.companion.repository.CompanionStateRepository;
import com.holzyn.actor.shared.dto.CompanionDraft;
import com.holzyn.actor.shared.dto.CompanionPatch;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.port.PresenceClockPort;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 建档与补丁语义：默认值成组出现、null 表示不改、删除是软删。
 *
 * <p>这些断言的共同点是"不报错但会悄悄错"：新建角色少了人设会安静地退化成通用助手；
 * 补丁把没传的字段当成清空会安静地抹掉用户设定；硬删会安静地带走已经发生过的对话。</p>
 */
class CompanionProfileServiceTest {

    private CompanionProfileRepository profiles;
    private CompanionScheduleRepository schedules;
    private CompanionStateRepository states;
    private CompanionProfileService service;

    @BeforeEach
    void setUp() {
        profiles = mock(CompanionProfileRepository.class);
        schedules = mock(CompanionScheduleRepository.class);
        states = mock(CompanionStateRepository.class);
        PresenceClockPort clock = mock(PresenceClockPort.class);
        when(clock.nowEpochMilli()).thenReturn(1_700_000_000_000L);
        when(profiles.save(any(CompanionProfile.class))).thenAnswer(invocation -> {
            CompanionProfile profile = invocation.getArgument(0);
            if (profile.getId() == null) {
                profile.setId(7L);
            }
            return profile;
        });
        when(schedules.save(any(CompanionSchedule.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(states.save(any(CompanionState.class))).thenAnswer(invocation -> invocation.getArgument(0));
        service = new CompanionProfileService(profiles, schedules, states,
                new CompanionPluginSettings(true, "jingjing"), clock, mock(CompanionBondService.class));
    }

    @Test
    @DisplayName("建档：名字之外的字段全按模板补齐，并同事务建好作息与状态")
    void createFillsTemplateDefaults() {
        CompanionProfile profile = service.create(new CompanionDraft(null, "  小鲸  ", null, null,
                null, null, null, null));

        assertEquals("小鲸", profile.getName());
        assertEquals("jingjing", profile.getTemplateKey());
        assertEquals("主人", profile.getCallSign(), "没填称呼时用模板默认称呼");
        assertNotNull(profile.getPersonaJson(), "人设 JSON 必须有内容：空人设会让第一次对话退化成通用助手");
        assertEquals(CompanionProfileService.DEFAULT_TIMEZONE, profile.getTimezone());
        assertEquals(1, profile.getStatus());
        assertNull(profile.getSystemPrompt(), "没有补充设定时保持为空（设定卡不追加该段）");

        verify(schedules).save(any(CompanionSchedule.class));
        verify(states).save(any(CompanionState.class));
    }

    @Test
    @DisplayName("建档：名字为空或全是空白时拒绝（不能有「无名角色」）")
    void createRejectsBlankName() {
        BizException error = assertThrows(BizException.class,
                () -> service.create(new CompanionDraft(null, "   ", null, null, null, null, null, null)));
        assertTrue(error.getMessage().contains("名字"), error.getMessage());
    }

    @Test
    @DisplayName("建档：未知模板键直接拒绝，不静默套默认模板")
    void createRejectsUnknownTemplate() {
        BizException error = assertThrows(BizException.class,
                () -> service.create(new CompanionDraft(null, "小鲸", null, null, "nope", null, null, null)));
        assertTrue(error.getMessage().contains("模板"), error.getMessage());
    }

    @Test
    @DisplayName("建档：非法时区拒绝（她的「今天」依赖它）")
    void createRejectsUnknownTimeZone() {
        BizException error = assertThrows(BizException.class,
                () -> service.create(new CompanionDraft(null, "小鲸", null, null, null, null, null, "Mars/Base")));
        assertTrue(error.getMessage().contains("时区"), error.getMessage());
    }

    @Test
    @DisplayName("补丁：null 表示不改（漏传字段不会抹掉用户设定）")
    void patchNullMeansKeep() {
        CompanionProfile existing = existingProfile();
        when(profiles.findByIdAndStatus(7L, 1)).thenReturn(Optional.of(existing));

        service.update(7L, new CompanionPatch(null, null, null, null, null, null));

        assertEquals("小鲸", existing.getName());
        assertEquals("主人", existing.getCallSign());
        assertNull(existing.getAvatarUrl());
    }

    @Test
    @DisplayName("补丁：空串表示恢复默认（称呼回到模板默认值）")
    void patchEmptyStringResetsToDefault() {
        CompanionProfile existing = existingProfile();
        existing.setCallSign("阿爸");
        when(profiles.findByIdAndStatus(7L, 1)).thenReturn(Optional.of(existing));

        service.update(7L, new CompanionPatch(null, "", null, null, null, null));

        assertEquals("主人", existing.getCallSign());
    }

    @Test
    @DisplayName("删除是软删：只置状态，不物理删除（消息与记忆保留）")
    void deleteIsSoft() {
        CompanionProfile existing = existingProfile();
        when(profiles.findById(7L)).thenReturn(Optional.of(existing));

        service.delete(7L);

        assertEquals(0, existing.getStatus());
        verify(profiles).save(existing);
        verify(profiles, never()).delete(any(CompanionProfile.class));
    }

    @Test
    @DisplayName("取不到角色时 404（调用方不该拿到半份数据）")
    void requireMissingThrowsNotFound() {
        when(profiles.findByIdAndStatus(9L, 1)).thenReturn(Optional.empty());
        BizException error = assertThrows(BizException.class, () -> service.require(9L));
        assertEquals(404, error.getCode());
    }

    @Test
    @DisplayName("建档：用户填的维合并到模板上，不整份替换（否则她就只剩一句自我介绍）")
    void createMergesPersonaOverTemplate() {
        CompanionProfile profile = service.create(new CompanionDraft(null, "小鲸", null, null, null,
                "{\"identity\":\"一只住在显示器后面的猫\"}", null, null));

        assertTrue(profile.getPersonaJson().contains("一只住在显示器后面的猫"), profile.getPersonaJson());
        assertTrue(profile.getPersonaJson().contains("嘴硬心软"),
                "模板里的其它维必须还在：" + profile.getPersonaJson());
        assertTrue(profile.getPersonaJson().contains("boundaries"), "底线也不能因为用户填了一句就丢");
    }

    @Test
    @DisplayName("模板升级：只改「从没动过」的旧版人设，用户写过的一个字都不动")
    void upgradeOnlyTouchesUntouchedTemplatePersona() {
        String legacy = CompanionTemplateCatalog.legacyPersonas(CompanionTemplateCatalog.defaultKey()).get(0);
        CompanionProfile untouched = existingProfile();
        untouched.setPersonaJson(legacy);
        CompanionProfile edited = existingProfile();
        edited.setId(8L);
        edited.setPersonaJson("{\"identity\":\"我自己写的\"}");
        when(profiles.findByStatusOrderByUpdatedAtDesc(1)).thenReturn(List.of(untouched, edited));

        int upgraded = service.upgradeTemplatePersonas();

        assertEquals(1, upgraded);
        assertTrue(untouched.getPersonaJson().contains("\"appearance\""), "旧版默认人设要升级到当前模板");
        assertEquals("{\"identity\":\"我自己写的\"}", edited.getPersonaJson(), "用户改过的人设一个字都不动");
        verify(profiles).save(untouched);
        verify(profiles, never()).save(edited);
    }

    @Test
    @DisplayName("模板升级：已经是当前版本时不重复写库（每次启动都写一遍等于改 updatedAt）")
    void upgradeSkipsCurrentTemplate() {
        CompanionProfile profile = existingProfile();
        profile.setPersonaJson(CompanionTemplateCatalog.require(profile.getTemplateKey()).personaJson());
        when(profiles.findByStatusOrderByUpdatedAtDesc(1)).thenReturn(List.of(profile));

        assertEquals(0, service.upgradeTemplatePersonas());
        verify(profiles, never()).save(any(CompanionProfile.class));
    }

    private CompanionProfile existingProfile() {
        CompanionProfile profile = new CompanionProfile();
        profile.setId(7L);
        profile.setName("小鲸");
        profile.setCallSign("主人");
        profile.setTemplateKey("jingjing");
        profile.setPersonaJson("{}");
        profile.setTimezone(CompanionProfileService.DEFAULT_TIMEZONE);
        profile.setStatus(1);
        return profile;
    }
}
