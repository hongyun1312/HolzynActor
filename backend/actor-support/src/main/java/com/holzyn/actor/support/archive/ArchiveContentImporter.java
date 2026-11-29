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

package com.holzyn.actor.support.archive;

/**
 * 归档内容导入器（Spring 组件 SPI）：每个"能装进 {@code .holzyn} 的模块"实现一个。
 *
 * <p><b>为什么要这层抽象</b>：容器只有一个导入入口，但内容属于不同插件；让容器去认识每个插件，
 * 插件化就退化成"把大单体切成小单体再耦合回去"。反过来，插件各自实现本接口、由 Spring 按类型
 * 收集，容器只按 {@link #kind()} 路由——新增一种内容不需要改容器代码。</p>
 *
 * <p><b>实现约定</b>：实现方拿到的 {@code packageRoot} 是已解包到临时目录的包根，负责校验自己那块
 * 内容、写库并返回摘要；不得删除 {@code packageRoot}（生命周期归容器）。</p>
 *
 * <p>所属构件：actor-support（技术支撑，无业务语义）</p>
 */
public interface ArchiveContentImporter {

    /**
     * 本导入器认识的内容类型（与 {@link ArchiveContent#kind()} 对应，大小写不敏感）。
     *
     * @return 内容类型（如 {@code companion}）
     */
    String kind();

    /**
     * 导入一块内容。
     *
     * @param content      清单里的内容块描述
     *
     * @param packageRoot 已解包的包根目录
     *
     * @return 导入摘要（非空）
     */
    ArchiveImportReport importContent(ArchiveContent content, java.nio.file.Path packageRoot);
}
