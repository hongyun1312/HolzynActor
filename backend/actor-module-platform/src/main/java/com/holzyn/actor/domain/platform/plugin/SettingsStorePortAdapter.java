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

package com.holzyn.actor.domain.platform.plugin;

import com.holzyn.actor.domain.settings.entity.ActorSetting;
import com.holzyn.actor.domain.settings.repository.ActorSettingRepository;
import com.holzyn.actor.shared.dto.platform.SettingEntryView;
import com.holzyn.actor.shared.port.platform.SettingsStorePort;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.List;

/**
 * 设置项读写端口的过渡实现（随 platform 构件收口）。
 *
 * <p><b>为什么 {@code clearPrefix} 用「读全量再过滤」而不是派生查询</b>：{@code actor_setting}
 * 是小表（几十行），而 legacy 的「重置全部」本来就是 {@code findAll + deleteAll}。
 * 派生一个 {@code deleteBySettingKeyStartingWith} 会改掉 JPA 的 flush 时序，
 * 让「删除条数」在同一个事务里变得不确定——行为零变化优先。</p>
 *
 * <p><b>为什么空前缀表示「全部」</b>：legacy 的「重置全部」删的是整张表，
 * 而它当时是唯一使用这张表的模块。端口保留这个语义（空串=全部），
 * 并在文档里写死，避免下一个调用方以为「空串=什么都不删」。</p>
 */
public class SettingsStorePortAdapter implements SettingsStorePort {

    private final ObjectProvider<ActorSettingRepository> repositoryProvider;

    /**
     * 构造器。
     *
     * @param repositoryProvider 设置表仓储（可能不存在）
     */
    public SettingsStorePortAdapter(ObjectProvider<ActorSettingRepository> repositoryProvider) {
        this.repositoryProvider = repositoryProvider;
    }

    @Override
    public List<SettingEntryView> all() {
        ActorSettingRepository repository = repositoryProvider.getIfAvailable();
        if (repository == null) {
            return List.of();
        }
        List<ActorSetting> rows = repository.findAllByOrderByIdAsc();
        if (rows == null || rows.isEmpty()) {
            return List.of();
        }
        List<SettingEntryView> out = new ArrayList<>(rows.size());
        for (ActorSetting row : rows) {
            if (row == null || row.getSettingKey() == null) {
                continue;
            }
            out.add(new SettingEntryView(row.getSettingKey(), row.getSettingValue()));
        }
        return out;
    }

    @Override
    public boolean exists(String key) {
        ActorSettingRepository repository = repositoryProvider.getIfAvailable();
        return repository != null && key != null && repository.existsBySettingKey(key);
    }

    @Override
    public String valueOf(String key) {
        ActorSettingRepository repository = repositoryProvider.getIfAvailable();
        if (repository == null || key == null) {
            return null;
        }
        ActorSetting row = repository.findBySettingKey(key).orElse(null);
        return row == null ? null : row.getSettingValue();
    }

    @Override
    public void put(String key, String value, String description) {
        ActorSettingRepository repository = repositoryProvider.getIfAvailable();
        if (repository == null || key == null) {
            return;
        }
        ActorSetting row = repository.findBySettingKey(key).orElseGet(ActorSetting::new);
        row.setSettingKey(key);
        row.setSettingValue(value);
        if (description != null) {
            row.setDescription(description);
        }
        repository.save(row);
    }

    @Override
    public void remove(String key) {
        ActorSettingRepository repository = repositoryProvider.getIfAvailable();
        if (repository != null && key != null) {
            repository.deleteBySettingKey(key);
        }
    }

    @Override
    public int clearPrefix(String prefix) {
        ActorSettingRepository repository = repositoryProvider.getIfAvailable();
        if (repository == null) {
            return 0;
        }
        List<ActorSetting> rows = repository.findAllByOrderByIdAsc();
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        List<ActorSetting> matched = new ArrayList<>();
        for (ActorSetting row : rows) {
            if (row == null || row.getSettingKey() == null) {
                continue;
            }
            if (prefix == null || prefix.isEmpty() || row.getSettingKey().startsWith(prefix)) {
                matched.add(row);
            }
        }
        if (!matched.isEmpty()) {
            repository.deleteAll(matched);
        }
        return matched.size();
    }
}
