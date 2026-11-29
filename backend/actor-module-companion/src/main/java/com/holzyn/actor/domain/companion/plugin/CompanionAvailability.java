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

package com.holzyn.actor.domain.companion.plugin;

import com.holzyn.actor.shared.error.BizException;
import org.springframework.stereotype.Component;

/**
 * 陪伴插件的可用性闸门。
 *
 * <p><b>为什么关闭时返回 501 而不是让接口消失</b>：接口消失（404）会让前端把"插件关了"
 * 显示成"功能坏了"：它只能看到一个不存在的地址。501 说明"这个能力没有装配"，和"没实现"、
 * "没权限"都能区分开。</p>
 *
 * <p><b>为什么闸门在控制器而不是服务里</b>：服务是域逻辑，域逻辑不存在"被关闭"这回事——
 * 它要么被调用，要么不被调用。把开关判断塞进服务，会逼每个服务方法都先问一遍"我能干活吗"。</p>
 */
@Component
public class CompanionAvailability {

    /** 插件关闭时的提示。 */
    public static final String DISABLED_MESSAGE =
            "陪伴插件未启用（holzyn.actor.plugins.companion.enabled=false）：陪伴入口与接口不可用，已存在的角色与消息不会被删除";

    private final CompanionPluginSettings settings;

    public CompanionAvailability(CompanionPluginSettings settings) {
        this.settings = settings;
    }

    /**
     * 插件是否启用。
     *
     * @return true=启用
     */
    public boolean enabled() {
        return settings.enabled();
    }

    /**
     * 要求插件已启用，否则拒绝。
     *
     * @throws BizException 插件已关闭（501）
     */
    public void requireEnabled() {
        if (!enabled()) {
            throw new BizException(501, DISABLED_MESSAGE);
        }
    }
}
