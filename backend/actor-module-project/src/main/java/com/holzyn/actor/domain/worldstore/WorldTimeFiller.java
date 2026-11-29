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

package com.holzyn.actor.domain.worldstore;

import jakarta.persistence.EntityManagerFactory;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

import org.hibernate.HibernateException;
import org.hibernate.engine.spi.EntityEntry;
import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.engine.spi.Status;
import org.hibernate.event.internal.DefaultFlushEntityEventListener;
import org.hibernate.event.spi.EventType;
import org.hibernate.event.spi.FlushEntityEvent;
import org.hibernate.event.spi.PreInsertEvent;
import org.hibernate.event.spi.PreInsertEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.stereotype.Component;

/**
 * R5 标准列的运行时填充器：{@code game_second} / {@code created_at} / {@code updated_at}。
 *
 * <p><b>为什么需要两个监听器，而不是一个 {@code @PrePersist}</b>：新增与更新在 Hibernate 里走的是
 * 两条完全不同的路径——</p>
 * <ul>
 *   <li><b>新增</b>：{@code persist()} 当场把 {@code EntityInsertAction} 塞进动作队列，
 *   flush 时直接执行 INSERT，<b>不会</b>再问一遍 {@code FlushEntityEventListener}。因此新增只能在
 *   {@link PreInsertEventListener} 里改 {@code event.getState()}（那正是 INSERT 语句用的值数组）。</li>
 *   <li><b>更新</b>：flush 时逐实体做脏检查，{@code PreUpdate} 阶段脏字段集合<b>已经算完</b>，
 *   在回调里改一个本来不脏的字段，UPDATE 语句里根本不会出现该列。因此更新必须在
 *   {@link DefaultFlushEntityEventListener}（脏检查之前）改实体本身。</li>
 * </ul>
 * <p>两个路径都要覆盖，所以本类同时实现两者；任何一条走错，症状都是「列悄悄不更新」，不会报错。</p>
 *
 * <p><b>为什么继承默认 flush 监听器而不替换</b>：版本自增（{@code @Version}）、脏检查、ID 校验都在
 * {@link DefaultFlushEntityEventListener} 里；本类只在 {@code super.onFlushEntity} 之前补值。</p>
 *
 * <p><b>只填空值，不覆盖业务值</b>：{@code game_second} 在若干表里是<b>业务时刻</b>（状态变更秒、
 * 记忆形成秒、账本记账秒），由服务层显式写入。填充器只在该字段为空时用当前世界秒兜底，否则会把
 * 「事件发生的时间」改写成「落库的时间」，两者在批量补写场景下相差很远。</p>
 *
 * <p><b>更新时只在业务字段真的变了才动 {@code updated_at}</b>：无条件写当前时间会让实体在
 * 「本轮 flush」永远看起来是脏的，Hibernate 于是再发一条 UPDATE，{@code row_version} 白涨 1
 * （A3 首版就是这么把「首次写入 = 0」打成 1 的）。判断口径是「实体当前属性值 vs
 * {@link EntityEntry#getLoadedState()} 逐项比对」，与 Hibernate 自己的脏检查同源。</p>
 *
 * <p><b>没有 {@code projectId} 的表也能拿到世界秒</b>：{@code act.action_log}、
 * {@code soc.dialogue_message}、{@code soc.talk_message} 三张表历史上没建归属列，实体自然拿不到
 * 项目 ID，早先的实现于是统一写 0——症状是「行动与对白的世界时间恒为 0」，而同库其它表都是准的。
 * 现在改为回退读活动世界的时钟行（{@link WorldSecondReader#resolveActive}）：单活动世界模型下
 * {@code wld.world_clock} 只有一行，不需要实体回答「我是哪个项目的」。</p>
 *
 * <p><b>审计列用真实时钟，不用世界时钟</b>：{@code created_at}/{@code updated_at} 是运维语义的
 * 墙上时钟（既往所有 {@code @PrePersist} 也是这么写的）；换成世界时间会让「这行什么时候写进来的」
 * 在暂停的世界里永远不变。世界时间只进 {@code game_second}。</p>
 */
@Component
public class WorldTimeFiller extends DefaultFlushEntityEventListener
        implements PreInsertEventListener, SmartInitializingSingleton {

    /** 世界时间轴列（R5 标准列）。 */
    static final String GAME_SECOND = "gameSecond";

    /** 创建时间列。 */
    static final String CREATED_AT = "createdAt";

    /** 更新时间列。 */
    static final String UPDATED_AT = "updatedAt";

    /** 项目归属列（世界秒按项目取）。 */
    static final String PROJECT_ID = "projectId";

    private static final Logger log = LoggerFactory.getLogger(WorldTimeFiller.class);

    private final EntityManagerFactory entityManagerFactory;

    private final WorldSecondReader secondReader;

    /** 实体类 → 四个列的反射句柄（更新路径用，只解析一次）。 */
    private final Map<Class<?>, Columns> columnsByClass = new ConcurrentHashMap<>();

    /** 实体类 → 状态数组下标（新增路径用，缺失为 -1）。 */
    private final Map<Class<?>, int[]> slotsByClass = new ConcurrentHashMap<>();

    /** 已经告警过的类，避免刷屏。 */
    private final Map<Class<?>, Boolean> warned = new ConcurrentHashMap<>();

    /**
     * 构造填充器。
     *
     * @param entityManagerFactory Spring 管理的实体管理器工厂（用于注册本监听器）
     * @param secondReader         世界秒读取器
     */
    public WorldTimeFiller(EntityManagerFactory entityManagerFactory, WorldSecondReader secondReader) {
        this.entityManagerFactory = entityManagerFactory;
        this.secondReader = secondReader;
    }

    /**
     * 把本实例注册成 Hibernate 的新增与更新监听器（新增追加、更新替换默认实现但继承其行为）。
     */
    @Override
    public void afterSingletonsInstantiated() {
        installOn(entityManagerFactory.unwrap(SessionFactoryImplementor.class));
    }

    /**
     * 在给定 SessionFactory 上安装本监听器（Spring 装配与测试共用同一条路径）。
     *
     * @param factory Hibernate 会话工厂
     */
    public void installOn(SessionFactoryImplementor factory) {
        factory.getEventListenerRegistry().appendListeners(EventType.PRE_INSERT, this);
        factory.getEventListenerRegistry().setListeners(EventType.FLUSH_ENTITY, this);
        log.info("[R5] 世界时间填充器已注册：game_second / created_at / updated_at（新增 + 更新双路径）");
    }

    /**
     * 新增路径：直接改 INSERT 语句用的值数组。
     *
     * @param event 新增事件
     *
     * @return 永远 {@code false}（不否决插入）
     */
    @Override
    public boolean onPreInsert(PreInsertEvent event) {
        try {
            fillInsertState(event);
        } catch (RuntimeException e) {
            warnOnce(event.getEntity() == null ? null : event.getEntity().getClass(), e.toString());
        }
        return false;
    }

    /**
     * 更新路径：在脏检查之前补齐 {@code updated_at}，随后交给默认实现。
     *
     * @param event flush 事件
     *
     * @throws HibernateException 默认实现抛出的异常一律透传
     */
    @Override
    public void onFlushEntity(FlushEntityEvent event) throws HibernateException {
        try {
            fillUpdate(event);
        } catch (RuntimeException e) {
            // 填充是「锦上添花」，绝不能把一次业务写入变成失败（老数据/特殊字段类型都可能走到这里）
            warnOnce(event.getEntity() == null ? null : event.getEntity().getClass(), e.toString());
        }
        super.onFlushEntity(event);
    }

    private void fillInsertState(PreInsertEvent event) {
        Object entity = event.getEntity();
        if (entity == null) {
            return;
        }
        Object[] state = event.getState();
        if (state == null) {
            return;
        }
        Columns columns = columnsOf(entity.getClass());
        int[] slots = slotsOf(entity.getClass(), event.getPersister());
        LocalDateTime now = LocalDateTime.now();
        // 同时写实体与 INSERT 值数组：Hibernate 各版本取值的入口不唯一（实体属性 / 事件 state），
        // 只写一边就会出现「回调跑了、库里还是空」这种不报错的静默失效。
        Object createdAt = valueAt(columns.createdAt, slots[1], entity, state);
        if (columns.createdAt != null && createdAt == null) {
            write(columns.createdAt, entity, now);
            put(state, slots[1], now);
        }
        Object updatedAt = valueAt(columns.updatedAt, slots[2], entity, state);
        if (columns.updatedAt != null && updatedAt == null) {
            write(columns.updatedAt, entity, now);
            put(state, slots[2], now);
        }
        Object gameSecond = valueAt(columns.gameSecond, slots[0], entity, state);
        if (columns.gameSecond == null || gameSecond != null) {
            return;
        }
        Object projectId = valueAt(columns.projectId, slots[3], entity, state);
        Long written = projectId instanceof Number number
                ? secondReader.resolve(event.getSession(), number.longValue())
                : secondReader.resolveActive(event.getSession());
        write(columns.gameSecond, entity, written);
        put(state, slots[0], written);
    }

    private static Object valueAt(Field field, int slot, Object entity, Object[] state) {
        if (field != null) {
            try {
                field.setAccessible(true);
                return field.get(entity);
            } catch (ReflectiveOperationException ignored) {
                return null;
            }
        }
        return slot >= 0 && slot < state.length ? state[slot] : null;
    }

    private static void put(Object[] state, int slot, Object value) {
        if (slot >= 0 && slot < state.length) {
            state[slot] = value;
        }
    }

    private void fillUpdate(FlushEntityEvent event) {
        Object entity = event.getEntity();
        if (entity == null) {
            return;
        }
        EntityEntry entry = event.getEntityEntry();
        if (entry == null || entry.getStatus() == Status.DELETED) {
            return;
        }
        Columns columns = columnsOf(entity.getClass());
        if (columns.updatedAt == null) {
            return;
        }
        if (businessChanged(entry, entity)) {
            write(columns.updatedAt, entity, LocalDateTime.now());
        }
    }

    /**
     * 业务字段是否已经变了（与 {@link EntityEntry#getLoadedState()} 逐属性比对）。
     *
     * <p>为什么自己比一遍而不是读 {@code dirtyProperties}：本监听器跑在脏检查<b>之前</b>，
     * 那一栏此刻还是空的。比对口径与 Hibernate 的脏检查一致（按映射属性逐项比，数组用深度比较）。</p>
     *
     * @param entry  实体条目（含加载快照）
     * @param entity 实体实例
     *
     * @return true 表示至少有一个映射属性与快照不同
     */
    private boolean businessChanged(EntityEntry entry, Object entity) {
        Object[] loaded = entry.getLoadedState();
        Object[] current = entry.getPersister().getPropertyValues(entity);
        if (loaded == null || current == null || loaded.length != current.length) {
            return true;
        }
        for (int i = 0; i < current.length; i++) {
            if (!Objects.deepEquals(loaded[i], current[i])) {
                return true;
            }
        }
        return false;
    }

    private int[] slotsOf(Class<?> type, EntityPersister persister) {
        return slotsByClass.computeIfAbsent(type, key -> {
            String[] names = persister.getPropertyNames();
            return new int[]{
                    indexOf(names, GAME_SECOND),
                    indexOf(names, CREATED_AT),
                    indexOf(names, UPDATED_AT),
                    indexOf(names, PROJECT_ID)};
        });
    }

    private static int indexOf(String[] names, String name) {
        for (int i = 0; i < names.length; i++) {
            if (name.equals(names[i])) {
                return i;
            }
        }
        return -1;
    }

    private Columns columnsOf(Class<?> type) {
        return columnsByClass.computeIfAbsent(type, key -> new Columns(
                field(key, GAME_SECOND),
                field(key, CREATED_AT),
                field(key, UPDATED_AT),
                field(key, PROJECT_ID)));
    }

    private Field field(Class<?> type, String name) {
        Class<?> current = type;
        while (current != null && current != Object.class) {
            try {
                Field field = current.getDeclaredField(name);
                field.setAccessible(true);
                return field;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private void write(Field field, Object entity, Object value) {
        try {
            Class<?> type = field.getType();
            if (type == long.class || type == Long.class) {
                field.set(entity, value instanceof Number number ? number.longValue() : 0L);
                return;
            }
            if (type == LocalDateTime.class && value instanceof LocalDateTime time) {
                field.set(entity, time);
                return;
            }
            warnOnce(entity.getClass(), "不支持的时间列类型：" + field.getName() + " (" + type.getSimpleName() + ")");
        } catch (ReflectiveOperationException e) {
            warnOnce(entity.getClass(), e.toString());
        }
    }

    private void warnOnce(Class<?> type, String reason) {
        if (type == null) {
            return;
        }
        if (warned.putIfAbsent(type, Boolean.TRUE) == null) {
            log.warn("[R5] 标准列填充跳过 {}：{}", type.getSimpleName(), reason);
        }
    }

    /** 一个实体类上解析出的四个反射句柄（缺失为 {@code null}）。 */
    private record Columns(Field gameSecond, Field createdAt, Field updatedAt, Field projectId) {
    }
}
