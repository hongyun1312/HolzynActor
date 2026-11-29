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

package com.holzyn.actor.domain.companion.chat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 生产环境的等待与随机实现。
 *
 * <p><b>为什么被中断时不再抛</b>：SSE 连接可能在等待中途断开，此时中断只说明"没人听了"，
 * 不是错误。恢复中断标记并返回，让调用方在下一次发送时自然发现连接已断。</p>
 */
@Component
public class SystemCompanionChatTimer implements CompanionChatTimer {

    private static final Logger log = LoggerFactory.getLogger(SystemCompanionChatTimer.class);

    @Override
    public double nextDouble() {
        return ThreadLocalRandom.current().nextDouble();
    }

    @Override
    public void sleep(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.debug("[companion] 等待被中断（多半是连接已断开），毫秒={}", millis);
        }
    }
}
