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

package com.holzyn.actor.runtime.journal;


import java.lang.reflect.RecordComponent;
import com.holzyn.actor.shared.event.DomainEvent;

/**
 * 域事件 → 账本载荷 JSON（R4a-A3）。
 *
 * <p><b>为什么手写而不用 Jackson</b>：容器的编译期依赖是「{@code actor-shared} + Spring 技术依赖」
 * （施工图 §4.1 边界三原则之一）。为了把一个由 5 种标量组成的 record 变成 JSON 而给容器引入
 * 序列化库，等于让「容器不懂业务」这条边界从一个 record 开始松动。这里的序列化只有 <b>40 行</b>，
 * 而且比库更严格——它<b>只认标量</b>，遇到嵌套结构直接抛异常（见下）。</p>
 *
 * <p><b>为什么「只认标量」是特性而不是缺陷</b>：账本的 {@code payload_json} 是给人看、给回放
 * 逐行读的<b>扁平事实</b>。一旦某个事件的载荷里出现嵌套 record 或集合，说明它携带的是
 * 「一整棵对象图」，那更适合留在业务侧，而不是塞进账本每一行。遇到这种事件直接失败（由调用方
 * 降级并报 ERROR），比悄悄把对象 {@code toString()} 进去、让回放读到一串
 * {@code Foo@1a2b3c} 要好得多。</p>
 *
 * <p><b>为什么分量顺序就是声明顺序</b>：{@link Class#getRecordComponents()} 保证返回声明顺序。
 * 去重键里的 {@code payloadHash16} 依赖载荷的字节稳定性——同一事件两次序列化必须得到同一串，
 * 否则「同一事实同一行」立刻失效。用声明顺序（而不是 {@code HashMap} 的迭代顺序）是这条承诺的前提。</p>
 */
final class DomainEventJson {

    private DomainEventJson() {
    }

    /**
     * 把域事件序列化成扁平 JSON 对象。
     *
     * @param event 域事件（必须是非容器级事件的 record）
     *
     * @return JSON 文本（分量按声明顺序）
     *
     * @throws IllegalArgumentException 事件不是 record，或某个分量不是标量
     */
    static String toJson(DomainEvent event) {
        RecordComponent[] components = event.getClass().getRecordComponents();
        if (components == null || components.length == 0) {
            throw new IllegalArgumentException("域事件不是 record，无法扁平化：" + event.getClass().getName());
        }
        StringBuilder sb = new StringBuilder(96).append('{');
        for (int i = 0; i < components.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            RecordComponent component = components[i];
            sb.append('"').append(component.getName()).append("\":");
            Object value;
            try {
                value = component.getAccessor().invoke(event);
            } catch (ReflectiveOperationException e) {
                throw new IllegalArgumentException("读取事件分量失败：" + component.getName(), e);
            }
            appendValue(sb, component.getName(), value);
        }
        return sb.append('}').toString();
    }

    /**
     * 写入一个分量值（只接受标量）。
     *
     * @param sb 目标缓冲
     *
     * @param name 分量名（异常信息用）
     *
     * @param value 分量值
     *
     * @throws IllegalArgumentException 值不是标量
     */
    private static void appendValue(StringBuilder sb, String name, Object value) {
        if (value == null) {
            sb.append("null");
        } else if (value instanceof String text) {
            appendQuoted(sb, text);
        } else if (value instanceof Number || value instanceof Boolean) {
            sb.append(value);
        } else if (value instanceof Character ch) {
            appendQuoted(sb, String.valueOf(ch));
        } else if (value instanceof Enum<?> enumValue) {
            appendQuoted(sb, enumValue.name());
        } else {
            throw new IllegalArgumentException("域事件分量不是标量（" + name + " = "
                    + value.getClass().getName() + "）：账本载荷只接受扁平事实");
        }
    }

    /**
     * 写入带转义的 JSON 字符串。
     *
     * @param sb 目标缓冲
     *
     * @param text 原文
     */
    private static void appendQuoted(StringBuilder sb, String text) {
        sb.append('"');
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            switch (ch) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (ch < 0x20) {
                        sb.append(String.format("\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
                }
            }
        }
        sb.append('"');
    }
}
