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

package com.holzyn.actor.domain.worldmap.service;

import com.holzyn.actor.domain.sandbox.entity.ActorSandboxScene;
import com.holzyn.actor.domain.sandbox.entity.ActorSandboxState;
import com.holzyn.actor.domain.sandbox.repository.ActorSandboxSceneRepository;
import com.holzyn.actor.domain.sandbox.repository.ActorSandboxStateRepository;
import com.holzyn.actor.domain.sandbox.service.WorldSandboxStateService;
import com.holzyn.actor.domain.worldmap.config.WorldMapProperties;
import com.holzyn.actor.domain.worldmap.entity.ActorMovement;
import com.holzyn.actor.domain.worldmap.repository.ActorMovementRepository;
import com.holzyn.actor.domain.worldmap.vo.MovementVO;
import com.holzyn.actor.shared.port.world.LocationQueryPort;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Continuous movement state machine - the single entry point for real movement.
 *
 * <p>Start a move ({@link #startMove}), advance it in {@link #tick} by linear interpolation on the
 * current game second, interrupt it ({@link #cancelMove}), read it back
 * ({@link #listMovements}). Arrival settles the position, announces on SSE and fires the
 * approach hook.</p>
 *
 * <p>Travel time is pure arithmetic: distance in grids times metres per grid divided by walking
 * speed. The table, the interpolation and the SSE payload all use the centred sandbox domain,
 * while destination centres arrive as map coordinates and are converted once on the way in.</p>
 *
 * <p>No AI in this service, so short transactions are fine; SSE and hook failures never block the
 * write.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MovementService {

    /** Metres per grid, matching the Unity CoordinateTransformer default of 0.2. */
    static final double METERS_PER_GRID = 0.2;

    /** Default scene edge length. */
    static final int DEFAULT_SCENE_SIZE = 500;

    /** Arrival threshold in grids: closer than this counts as already there. */
    static final double ARRIVE_EPSILON = 0.5;

    private final ActorMovementRepository movementRepository;
    private final ActorSandboxStateRepository sandboxStateRepository;
    private final ActorSandboxSceneRepository sceneRepository;
    private final LocationQueryPort locationQueryPort;
    private final WorldMapProperties properties;

    /**
     * Read-only character names, used by event titles.
     *
     * <p>Titles land verbatim in the world log, the live view and character memories, so an
     * internal {@code npc:15} would hand players and models the primary key.</p>
     */
    private final com.holzyn.actor.shared.port.CharacterQueryPort characterQueryPort;

    /** Household repository: character to home mapping used when going home at night. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.worldmap.repository.ActorHomeMemberRepository homeMemberRepository;

    /** Home repository: coordinates and name of each home. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.worldmap.repository.ActorNpcHomeRepository homeRepository;

    /** Sandbox SSE hub for walking and arrival broadcasts; @Lazy breaks the hub-to-service cycle. */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.sandbox.service.WorldSandboxSseHub sandboxHub;

    /** Arrival hook: fires the approach stimulus for characters near the arrival point. */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.map.NpcArrivalPort npcArrivalPort;

    /**
     * World clock, read only to compute movement progress.
     *
 * <p>Must be @Lazy: the runtime port needs the engine, whose constructor chain comes
     * back through the npc state service to this service. Without breaking the cycle the real
     * startup fails with "Requested bean is currently in creation", which unit tests never see.</p>
     */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.world.WorldRuntimePort worldRuntimePort;

    /**
     * World event bus: move start, arrival and pass-by are also written as events, so the timeline
     * and the chronicle see them. @Lazy because a subscriber may lead back to this service.
     */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.world.WorldEventPublishPort worldEventPublishPort;

    /** Project port, used to resolve the owner user id of an event; falls back to 1L. */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.project.ProjectPort projectPort;

    /**
     * Authoritative movement engine: when present, {@link #startMove} forwards to it instead of
     * writing a second 0..500 sandbox track. Optional, so older sandbox worlds behave as before.
     */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.mapnav.service.NpcMovementService npcMovementService;

    /** Destination resolver: turns a spoken place name into map coordinates for the authority path. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.holzyn.actor.domain.mapnav.service.TargetResolver authorityTargetResolver;

    /** Identity fallback for the event owner id. */
    @org.springframework.beans.factory.annotation.Autowired
    private com.holzyn.actor.shared.port.IdentityPort identityPort;

    /**
     * Chance encounters on the way: when someone is nearby, the model decides whether the mover
     * stops to talk. @Lazy because this service, the encounter service and the hub form a cycle.
     */
    @org.springframework.context.annotation.Lazy
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MoveEncounterService moveEncounterService;

    /** Read-only map facade, used to find who is near a mover. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private WorldMapQueryService worldMapQueryService;

    // ==================== Pure statics (unit tested) ====================

    /**
     * Travel time in game seconds: straight-line grids times metres per grid, divided by walking
     * speed. A non-positive speed falls back to 0.05, and zero distance still costs one second.
     */
    public static long travelGameSeconds(double distGrids, double speedMps) {
        double speed = speedMps > 0 ? speedMps : 0.05;
        double secs = distGrids * METERS_PER_GRID / speed;
        return Math.max(1L, Math.round(secs));
    }

    /**
     * Linear interpolation between two points; progress is clamped to [0, 1].
     */
    public static double[] interpolate(double[] from, double[] to, double progress) {
        double t = Math.max(0d, Math.min(1d, progress));
        double x = from[0] + (to[0] - from[0]) * t;
        double z = from[1] + (to[1] - from[1]) * t;
        return new double[]{x, z};
    }

    /**
     * Heading in radians from one point to another; identical points yield 0.
     */
    public static double headingTo(double fromX, double fromZ, double toX, double toZ) {
        return Math.atan2(toZ - fromZ, toX - fromX);
    }

    /**
     * Map coordinate in [0, scene size) to the centred sandbox coordinate.
     *
     * <p>Delegates to {@code MapCoordinateSystem} so a third copy of "minus half the edge" never
     * appears. Both domains share an edge here; cross-domain work needs its ratio overload.</p>
     */
    static double mapToSandbox(double mapCoord, int sceneSize) {
        double s = sceneSize > 0 ? sceneSize : DEFAULT_SCENE_SIZE;
        return com.holzyn.actor.domain.mapnav.service.MapCoordinateSystem.mapToSandbox(mapCoord, s, s);
    }

    /**
     * Centred sandbox coordinate back to the map domain, in [0, scene size).
     */
    static double sandboxToMap(double sandboxCoord, int sceneSize) {
        double s = sceneSize > 0 ? sceneSize : DEFAULT_SCENE_SIZE;
        return com.holzyn.actor.domain.mapnav.service.MapCoordinateSystem.sandboxToMap(sandboxCoord, s, s);
    }

    // ==================== Starting a move ====================

    /**
     * Starts a real move for every trigger source: decision, daily plan, physiology, going home and
     * sandbox intervention.
     *
     * <p>The destination is the region centre of the target location when it has one, otherwise a
     * hash-derived point; the origin is the character's current sandbox position. A distance
     * within {@link #ARRIVE_EPSILON} arrives immediately without writing a row.</p>
     */
    public ActorMovement startMove(Long projectId, String npcRef, String npcType, String reason,
                                   Long targetLocationId, String targetLocationName, Long gameSecond) {
        if (projectId == null || npcRef == null || npcRef.isBlank() || reason == null || reason.isBlank()) {
            return null;
        }
        // Single movement engine: in an authoritative world positions are advanced 
        // NpcMovementService along actor_npc_path, and the old 0..500 sandbox track only remains as
        // a fallback. The hook sits here because crowd movement, going home and AI actions all
        // start at this entry point.
        if (npcMovementService != null && authorityTargetResolver != null) {
            try {
                com.holzyn.actor.domain.mapnav.service.TargetResolver.Resolved r =
                        authorityTargetResolver.resolve(projectId, targetLocationName).orElse(null);
                if (r != null) {
                    npcMovementService.startMove(projectId, npcRef, r.getX(), r.getZ(),
                            r.getFeatureCode() == null || r.getFeatureCode().isBlank()
                                    ? r.getTargetRef() : r.getFeatureCode(),
                            reason, gameSecond == null ? currentGameSecond(projectId) : gameSecond);
                    log.info("[移动] 权威世界改由 mapnav 推进，跳过沙盘轨迹：ref={} 目标={}（{}）",
                            npcRef, targetLocationName, reason);
                    return null;
                }
            } catch (Exception e) {
                log.warn("[移动] 权威推进失败（回退沙盘轨迹）: ref={} : {}", npcRef, e.getMessage());
            }
        }
        int sceneSize = sceneSizeOf(projectId);
        ActorSandboxState st = ensureSandboxState(projectId, npcType, npcRef);
        double[] from = new double[]{
                st.getPosX() == null ? 0d : st.getPosX(),
                st.getPosZ() == null ? 0d : st.getPosZ()};
        double[] to = resolveTargetPosition(projectId, targetLocationId, targetLocationName, sceneSize);
        return startMoveTo(projectId, npcRef, from, to, reason,
                targetLocationId, targetLocationName, gameSecond == null ? 0L : gameSecond);
    }

    /**
     * Starts a move between explicit points, with the same bookkeeping as {@link #startMove}.
     */
    public ActorMovement startMoveTo(Long projectId, String npcRef, double[] from, double[] to,
                                     String reason, Long targetLocationId, String targetLocationName,
                                     Long gameSecond) {
        if (projectId == null || npcRef == null || npcRef.isBlank() || from == null || to == null) {
            return null;
        }
        long gs = gameSecond == null ? 0L : gameSecond;
        double dist = Math.hypot(to[0] - from[0], to[1] - from[1]);
        // Already there: arrive directly and cancel any leftover walking row for this character.
        if (dist <= ARRIVE_EPSILON) {
            cancelMove(projectId, npcRef, gs);
            arriveAndSettle(projectId, npcRef, to, reason, targetLocationId, targetLocationName, gs);
            return null;
        }
        long travelSec = travelGameSeconds(dist, properties.getWalkSpeedGameMetersPerSecond());
        long arriveSec = gs + travelSec;
        // Interrupt and resume: one walking row per character. An existing row is reused and
        // re-targeted from the interrupt point, which also keeps two rows from fighting over the
        // same coordinates.
        ActorMovement m = movementRepository.findFirstByProjectIdAndCharacterRefAndStatusOrderByIdDesc(
                projectId, npcRef, ActorMovement.STATUS_WALKING).orElse(null);
        boolean reused = m != null;
        if (!reused) {
            m = new ActorMovement();
            m.setProjectId(projectId);
            m.setCharacterRef(npcRef);
        }
        m.setFromX(from[0]);
        m.setFromZ(from[1]);
        m.setToX(to[0]);
        m.setToZ(to[1]);
        m.setFromGameSecond(gs);
        m.setArriveGameSecond(arriveSec);
        m.setSpeed(properties.getWalkSpeedGameMetersPerSecond());
        m.setStatus(ActorMovement.STATUS_WALKING);
        m.setReason(reason);
        m.setTargetLocationId(targetLocationId);
        m.setTargetLocationName(truncate(targetLocationName, 100));
        ActorMovement saved = movementRepository.save(m);
        // Sandbox state goes to walking; tick advances the coordinates.
        setSandboxWalking(projectId, npcRef, from, to, gs, reason);
        publishWalking(projectId, npcRef, from, to, 0d, arriveSec, reason);
        // Move start is also written as an event and to the chronicle (kind=move_to).
        publishMoveEvent(projectId, npcRef, m.getTargetLocationName(), m.getTargetLocationId(),
                "move_to", "开始",
                "前往" + (m.getTargetLocationName() == null || m.getTargetLocationName().isBlank()
                        ? "目的地" : m.getTargetLocationName()),
                "move:" + saved.getId() + ":start", gs);
        log.debug("[移动] 发起{}：project={} ref={} reason={} {}→{} dist={}格 路程={}s 到点={}",
                reused ? "（重定向既有）" : "", projectId, npcRef, reason, fmt(from), fmt(to),
                Math.round(dist), travelSec, arriveSec);
        return saved;
    }

    // ==================== Engine tick ====================

    /**
     * Called once per tick: interpolates every walking row against the current game second.
     *
     * <p>Past the arrival second the character settles, announces and resets the sandbox state;
     * before it the position and heading are updated in place. One failing row never stops the
     * others, and the update switch can disable the whole pass.</p>
     */
    public void tick(Long projectId, Long gameSecond) {
        if (projectId == null || !properties.isTickUpdateEnabled() || gameSecond == null) {
            return;
        }
        List<ActorMovement> walking = movementRepository.findByProjectIdAndStatusOrderByIdAsc(
                projectId, ActorMovement.STATUS_WALKING);
        if (walking.isEmpty()) {
            return;
        }
        for (ActorMovement m : walking) {
            try {
                if (gameSecond >= m.getArriveGameSecond()) {
                    arrive(m, gameSecond);
                } else {
                    double progress = progressOf(m, gameSecond);
                    double[] pos = interpolate(
                            new double[]{m.getFromX(), m.getFromZ()},
                            new double[]{m.getToX(), m.getToZ()}, progress);
                    updateSandboxPos(projectId, m.getCharacterRef(), pos,
                            headingTo(m.getFromX(), m.getFromZ(), m.getToX(), m.getToZ()), gameSecond);
                    publishWalking(projectId, m.getCharacterRef(),
                            new double[]{m.getFromX(), m.getFromZ()},
                            new double[]{m.getToX(), m.getToZ()}, progress,
                            m.getArriveGameSecond(), m.getReason());
                    // Walk events are written at the 25/50/75% milestones only: at most three per
                    // leg, so a long walk cannot flood the event table.
                    publishWalkMilestone(projectId, m, progress, gameSecond);
                    // Chance encounter: the model decides asynchronously whether the mover stops.
                    // Cooldown and budget apply, failures fail open, and the hot path never blocks.
                    if (moveEncounterService != null && worldMapQueryService != null) {
                        try {
                            moveEncounterService.maybeEncounter(projectId, m.getCharacterRef(),
                                    pos[0], pos[1], gameSecond);
                        } catch (Exception e) {
                            log.warn("[移动] 途中交互触发失败（隔离继续）: ref={} : {}",
                                    m.getCharacterRef(), e.getMessage());
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("[移动] tick 推进失败（隔离继续）: id={} ref={} : {}", m.getId(), m.getCharacterRef(), e.getMessage());
            }
        }
    }

    /** Walk milestone event: one per 25% crossed, idempotent on the source key. */
    private void publishWalkMilestone(Long projectId, ActorMovement m, double progress, Long gameSecond) {
        int mile = (int) Math.floor(progress * 4); // 0..3, one step per 25%
        if (mile <= 0 || mile >= 4) {
            return;
        }
        String target = m.getTargetLocationName() == null || m.getTargetLocationName().isBlank()
                ? "目的地" : m.getTargetLocationName();
        publishMoveEvent(projectId, m.getCharacterRef(), m.getTargetLocationName(),
                m.getTargetLocationId(), "walk", "途中",
                "正在前往" + target + "的路上（约走完 " + (mile * 25) + "%）",
                "move:" + m.getId() + ":walk:" + mile, gameSecond);
    }

    /** Arrival: settle the position, announce, fire the hook and reset the sandbox state. */
    private void arrive(ActorMovement m, Long gameSecond) {
        m.setStatus(ActorMovement.STATUS_ARRIVED);
        movementRepository.save(m);
        double[] to = new double[]{m.getToX(), m.getToZ()};
        // Arrival is also written as an event and to the chronicle (kind=move_to).
        publishMoveEvent(m.getProjectId(), m.getCharacterRef(), m.getTargetLocationName(),
                m.getTargetLocationId(), "move_to", "到达",
                "到达" + (m.getTargetLocationName() == null || m.getTargetLocationName().isBlank()
                        ? "目的地" : m.getTargetLocationName()),
                "move:" + m.getId() + ":arrive", gameSecond);
        arriveAndSettle(m.getProjectId(), m.getCharacterRef(), to, m.getReason(),
                m.getTargetLocationId(), m.getTargetLocationName(), gameSecond);
    }

    /** Settles one arrival; shared by direct arrival and by the tick. */
    private void arriveAndSettle(Long projectId, String npcRef, double[] to, String reason,
                                 Long targetLocationId, String targetLocationName, Long gameSecond) {
        ActorSandboxState st = sandboxStateRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        if (st == null) {
            return;
        }
        st.setPosX(to[0]);
        st.setPosZ(to[1]);
        st.setHeading(headingTo(st.getPosX() == null ? 0d : st.getPosX(),
                st.getPosZ() == null ? 0d : st.getPosZ(), to[0], to[1]));
        st.setMoveState("idle");
        if (gameSecond != null) {
            st.setGameSecond(gameSecond);
        }
        sandboxStateRepository.save(st);
        try {
            if (sandboxHub != null) {
                sandboxHub.publishNpcArrived(projectId, npcRef, new double[]{to[0], 0d, to[1]}, st.getHeading());
                sandboxHub.publishNpcState(projectId, npcRef, st.getMoveState(),
                        st.getActionText(), st.getStatusText(), st.getGameSecond());
            }
        } catch (Exception e) {
            log.warn("[移动] 到达广播失败（不影响落库）: ref={} : {}", npcRef, e.getMessage());
        }
        // Approach hook: the characters already there react to the arrival, the mover does not.
        try {
            if (targetLocationName != null && !targetLocationName.isBlank()) {
                npcArrivalPort.notifyApproach(projectId, npcRef, targetLocationName, gameSecond);
            }
        } catch (Exception e) {
            log.warn("[移动] 到达挂钩失败（不影响落库）: ref={} : {}", npcRef, e.getMessage());
        }
        log.debug("[移动] 到达：project={} ref={} reason={} pos=({},{})", projectId, npcRef, reason,
                Math.round(to[0]), Math.round(to[1]));
    }

    // ==================== Interrupt ====================

    /**
     * Interrupts a move: the row becomes cancelled, the position freezes at the current
     * interpolation point and the sandbox state returns to idle. A character already standing
     * still is a no-op.
     */
    public void cancelMove(Long projectId, String npcRef, Long gameSecond) {
        if (projectId == null || npcRef == null || npcRef.isBlank()) {
            return;
        }
        movementRepository.findFirstByProjectIdAndCharacterRefAndStatusOrderByIdDesc(
                projectId, npcRef, ActorMovement.STATUS_WALKING).ifPresent(m -> {
            double[] stop;
            if (gameSecond != null && m.getFromGameSecond() != null && m.getArriveGameSecond() != null
                    && m.getArriveGameSecond() > m.getFromGameSecond()) {
                stop = interpolate(new double[]{m.getFromX(), m.getFromZ()},
                        new double[]{m.getToX(), m.getToZ()}, progressOf(m, gameSecond));
            } else {
                stop = new double[]{m.getFromX(), m.getFromZ()};
            }
            m.setStatus(ActorMovement.STATUS_CANCELLED);
            movementRepository.save(m);
            ActorSandboxState st = sandboxStateRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
            if (st != null) {
                st.setPosX(stop[0]);
                st.setPosZ(stop[1]);
                st.setMoveState("idle");
                sandboxStateRepository.save(st);
            }
            log.debug("[移动] 打断：project={} ref={} 停在 ({},{})", projectId, npcRef, Math.round(stop[0]), Math.round(stop[1]));
        });
    }

    // ==================== Going home at night ====================

    /**
     * Sends a character home when bedtime comes and it is not there yet. Resting afterwards is the
     * sleep hook's business, this method only starts the move.
     *
     * <p>No home, no repository, or already home within the threshold is a quiet no-op, so the
     * older "rest where you stand" behaviour still works.</p>
     */
    public void goHome(Long projectId, String npcRef, String npcType, Long gameSecond) {
        if (projectId == null || npcRef == null || npcRef.isBlank()
                || homeMemberRepository == null || homeRepository == null) {
            return;
        }
        try {
            com.holzyn.actor.domain.worldmap.entity.ActorHomeMember member =
                    homeMemberRepository.findByProjectIdAndCharacterRef(projectId, npcRef).orElse(null);
            if (member == null) {
                return;
            }
            com.holzyn.actor.domain.worldmap.entity.ActorNpcHome home =
                    homeRepository.findById(member.getHomeId()).orElse(null);
            if (home == null || home.getPosX() == null || home.getPosZ() == null
                    || com.holzyn.actor.domain.worldmap.entity.ActorNpcHome.STATUS_ABANDONED.equals(home.getStatus())) {
                return;
            }
            int sceneSize = sceneSizeOf(projectId);
            // Going home also follows the authority: writing a second track here would hand the
            // world two versions of where a character is.
            if (npcMovementService != null) {
                try {
                    npcMovementService.startMove(projectId, npcRef, home.getPosX(), home.getPosZ(),
                            home.getLocationId() == null ? null : String.valueOf(home.getLocationId()),
                            ActorMovement.REASON_HOME, gameSecond == null ? 0L : gameSecond);
                    log.info("[移动] 就寝回家改由 mapnav 推进（权威坐标），跳过沙盘轨迹：ref={} 家={}",
                            npcRef, home.getName());
                    return;
                } catch (Exception e) {
                    log.warn("[移动] 就寝回家权威推进失败（回退沙盘）: ref={} : {}", npcRef, e.getMessage());
                }
            }
            double[] to = new double[]{mapToSandbox(home.getPosX(), sceneSize), mapToSandbox(home.getPosZ(), sceneSize)};
            ActorSandboxState st = sandboxStateRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
            double[] from = st == null || st.getPosX() == null
                    ? new double[]{0d, 0d} : new double[]{st.getPosX(), st.getPosZ()};
            // Already home: skip, or the night fills up with repeated homecoming rows.
            if (Math.hypot(to[0] - from[0], to[1] - from[1]) <= ARRIVE_EPSILON) {
                return;
            }
            startMoveTo(projectId, npcRef, from, to, ActorMovement.REASON_HOME,
                    home.getLocationId(), home.getName(), gameSecond == null ? 0L : gameSecond);
        } catch (Exception e) {
            log.warn("[移动] 就寝回家发起失败（隔离继续）: ref={} : {}", npcRef, e.getMessage());
        }
    }

    // ==================== Read side ====================

    /**
     * Whether this character is walking right now.
     *
     * <p>The sandbox sync derives coordinates from the location name, which would overwrite a
     * position that tick is interpolating; callers use this to skip in-transit characters.</p>
     */
    public boolean isInTransit(Long projectId, String npcRef) {
        if (projectId == null || npcRef == null || npcRef.isBlank()) {
            return false;
        }
        try {
            return movementRepository.existsByProjectIdAndCharacterRefAndStatus(
                    projectId, npcRef, ActorMovement.STATUS_WALKING);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * The character's current walking row, or null; perception uses it for the "where and which
     * way" segment.
     */
    public ActorMovement inTransitMove(Long projectId, String npcRef) {
        if (projectId == null || npcRef == null || npcRef.isBlank()) {
            return null;
        }
        try {
            return movementRepository.findFirstByProjectIdAndCharacterRefAndStatusOrderByIdDesc(
                    projectId, npcRef, ActorMovement.STATUS_WALKING).orElse(null);
        } catch (Exception e) {
            log.warn("[移动] 在途行查询失败（返回空）: ref={} : {}", npcRef, e.getMessage());
            return null;
        }
    }

    /**
     * Everyone currently walking, with progress; the sandbox and the home map render from it.
     */
    public List<MovementVO> listMovements(Long projectId) {
        List<ActorMovement> walking = movementRepository.findByProjectIdAndStatusOrderByIdAsc(
                projectId, ActorMovement.STATUS_WALKING);
        Long currentSec = currentGameSecond(projectId);
        List<MovementVO> out = new ArrayList<>(walking.size());
        for (ActorMovement m : walking) {
            MovementVO vo = new MovementVO();
            vo.setProjectId(projectId);
            vo.setNpcRef(m.getCharacterRef());
            vo.setFromX(m.getFromX());
            vo.setFromZ(m.getFromZ());
            vo.setToX(m.getToX());
            vo.setToZ(m.getToZ());
            vo.setFromGameSecond(m.getFromGameSecond());
            vo.setArriveGameSecond(m.getArriveGameSecond());
            vo.setProgress(currentSec == null ? 0d : progressOf(m, currentSec));
            vo.setSpeed(m.getSpeed());
            vo.setReason(m.getReason());
            vo.setTargetLocationId(m.getTargetLocationId());
            vo.setTargetLocationName(m.getTargetLocationName());
            out.add(vo);
        }
        return out;
    }

    // ==================== Internals ====================

    /** Engine game second, or null when the clock is missing or unreadable. */
    private Long currentGameSecond(Long projectId) {
        try {
            return worldRuntimePort.currentGameSecond(projectId);
        } catch (Exception e) {
            return null;
        }
    }

    /** Progress of one move, clamped to [0, 1]; a zero-length leg counts as done. */
    public static double progressOf(ActorMovement m, long gameSecond) {
        if (m == null || m.getFromGameSecond() == null || m.getArriveGameSecond() == null
                || m.getArriveGameSecond() <= m.getFromGameSecond()) {
            return 0d;
        }
        long span = m.getArriveGameSecond() - m.getFromGameSecond();
        return Math.max(0d, Math.min(1d, (double) (gameSecond - m.getFromGameSecond()) / span));
    }

    /** Destination: region centre when the location has one, hash-derived point otherwise. */
    private double[] resolveTargetPosition(Long projectId, Long targetLocationId,
                                           String targetLocationName, int sceneSize) {
        if (targetLocationId != null && locationQueryPort != null) {
            try {
                com.holzyn.actor.shared.dto.world.WorldLocationView loc =
                        locationQueryPort.findById(targetLocationId);
                if (loc != null && loc.centerX() != null && loc.centerZ() != null) {
                    return new double[]{mapToSandbox(loc.centerX(), sceneSize),
                            mapToSandbox(loc.centerZ(), sceneSize)};
                }
            } catch (Exception e) {
                log.warn("[移动] 目标区域坐标解析失败（哈希派生兜底）: loc={} : {}", targetLocationId, e.getMessage());
            }
        }
        double[] pos = WorldSandboxStateService.derivePosition(targetLocationName, sceneSize);
        return new double[]{pos[0], pos[2]};
    }

    /** Finds or creates the sandbox state row that anchors the origin of a move. */
    private ActorSandboxState ensureSandboxState(Long projectId, String npcType, String npcRef) {
        ActorSandboxState st = sandboxStateRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        if (st != null) {
            return st;
        }
        ActorSandboxState created = new ActorSandboxState();
        created.setProjectId(projectId);
        created.setSceneId(sceneIdOf(projectId));
        created.setNpcType(npcType == null || npcType.isBlank()
                ? com.holzyn.actor.shared.util.NpcRefs.TYPE_SPECIAL : npcType);
        created.setNpcRef(npcRef);
        return sandboxStateRepository.save(created);
    }

    /** Marks the sandbox state as walking; tick moves the coordinates from here. */
    private void setSandboxWalking(Long projectId, String npcRef, double[] from, double[] to,
                                   Long gameSecond, String reason) {
        ActorSandboxState st = sandboxStateRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        if (st == null) {
            return;
        }
        st.setPosX(from[0]);
        st.setPosZ(from[1]);
        st.setHeading(headingTo(from[0], from[1], to[0], to[1]));
        st.setMoveState("walking");
        if (gameSecond != null) {
            st.setGameSecond(gameSecond);
        }
        sandboxStateRepository.save(st);
    }

    /** Writes the interpolated coordinates back to the sandbox row. */
    private void updateSandboxPos(Long projectId, String npcRef, double[] pos, double heading, Long gameSecond) {
        ActorSandboxState st = sandboxStateRepository.findByProjectIdAndNpcRef(projectId, npcRef).orElse(null);
        if (st == null) {
            return;
        }
        st.setPosX(pos[0]);
        st.setPosZ(pos[1]);
        st.setHeading(heading);
        if (gameSecond != null) {
            st.setGameSecond(gameSecond);
        }
        sandboxStateRepository.save(st);
    }

    /** Broadcasts walking progress; failures are swallowed. */
    private void publishWalking(Long projectId, String npcRef, double[] from, double[] to,
                                double progress, Long arriveGameSecond, String reason) {
        try {
            if (sandboxHub != null) {
                sandboxHub.publishNpcWalking(projectId, npcRef, new double[]{from[0], 0d, from[1]},
                        new double[]{to[0], 0d, to[1]}, progress, arriveGameSecond, reason);
            }
        } catch (Exception e) {
            log.warn("[移动] npc:walking 广播失败（不影响落库）: ref={} : {}", npcRef, e.getMessage());
        }
    }

    /**
     * Writes a move as a world event and to the chronicle: kind move_to, walk or pass_by, visible
     * to whoever is at that place. Idempotent on the source key and silent on failure, because the
     * movement itself still has to land.
     */
    private void publishMoveEvent(Long projectId, String npcRef, String targetLocationName,
                                  Long targetLocationId, String kind, String phase, String content,
                                  String sourceKey, Long gameSecond) {
        if (npcRef == null) {
            return;
        }
        publishMoveEvent(projectId, java.util.List.of(npcRef), targetLocationName, targetLocationId,
                kind, phase, content, sourceKey, gameSecond);
    }

    /**
     * Same as the single-party version, with every present character in {@code refs}: one for a
     * mover, both sides for a pass-by, so relevance weighs only the characters who were there.
     */
    private void publishMoveEvent(Long projectId, java.util.List<String> refs, String targetLocationName,
                                  Long targetLocationId, String kind, String phase, String content,
                                  String sourceKey, Long gameSecond) {
        if (projectId == null || refs == null || refs.isEmpty()) {
            return;
        }
        try {
            Long gameHour = gameSecond == null ? null : Math.floorDiv(gameSecond, 3600L);
            String target = targetLocationName == null || targetLocationName.isBlank()
                    ? null : targetLocationName;
            worldEventPublishPort.publish(eventUserId(projectId), projectId,
                    new com.holzyn.actor.shared.dto.world.WorldEventCommand(kind, "movement", "location",
                            titleNameOf(refs.get(0)) + "：" + phase + "移动"
                                    + (target == null ? "" : "（" + target + "）"),
                            content, null, gameHour, sourceKey,
                            null, refs, null, null, targetLocationId, target, null, null, null));
        } catch (Exception e) {
            log.warn("[移动] 移动事件落库失败（隔离继续）: ref={} kind={} : {}", refs.get(0), kind, e.getMessage());
        }
    }

    /**
     * Display name of a character ref for event titles, falling back to the ref itself.
     *
     * <p>Every movement title takes its name here, so a new event kind cannot forget to
     * humanise the id.</p>
     */
    private String titleNameOf(String characterRef) {
        if (characterRef == null || characterRef.isBlank() || characterQueryPort == null) {
            return characterRef;
        }
        int colon = characterRef.indexOf(':');
        if (colon <= 0 || !"npc".equalsIgnoreCase(characterRef.substring(0, colon))) {
            return characterRef;
        }
        try {
            long id = Long.parseLong(characterRef.substring(colon + 1).trim());
            String name = characterQueryPort.nameOf(id);
            return name == null || name.isBlank() ? characterRef : name.trim();
        } catch (Exception e) {
            log.debug("[移动] 事件标题角色名解析失败（回退引用）: ref={} : {}", characterRef, e.getMessage());
            return characterRef;
        }
    }

    /**
     * Title of a chance meeting, written as a scene rather than as a log line.
     *
     * <p>The previous form was a speaker name plus a "meeting on the way" tag: it named no action
     * and the tag leaked into memories and perceptions. The meeting happens mid-route in both
     * movement engines, and only one of them keeps sandbox coordinates current, so the place stays
     * generic instead of guessing a region the reader would believe.</p>
     */
    private String encounterTitle(String moverRef, String other, boolean stop) {
        return titleNameOf(moverRef) + "：半路遇见" + other + (stop ? "，停下搭话" : "，点头招呼");
    }

    /**
     * Pass-by event: the mover walked past someone. Both were there, so both go into
     * {@code characterRefs}, and the source key keeps the pair idempotent.
     */
    public void publishPassBy(Long projectId, String moverRef, Long movementId, String otherRef,
                              String otherName, Long gameSecond) {
        if (projectId == null || moverRef == null || otherRef == null) {
            return;
        }
        String other = otherName == null || otherName.isBlank() ? otherRef : otherName.trim();
        String target = "途经";
        // Both sides were there: the mover and the character walked past.
        java.util.List<String> refs = new java.util.ArrayList<>();
        refs.add(moverRef);
        refs.add(otherRef);
        publishMoveEvent(projectId, refs, target, null, "pass_by", "经过",
                "途中经过/迎面遇到" + other,
                "move:" + (movementId == null ? "?" : movementId) + ":pass:" + otherRef, gameSecond);
    }

    /**
     * Chance-encounter event: the mover stopped to talk, or only nodded. Both sides were there, so
     * both go into {@code characterRefs}; the source key is per pair and game day.
     *
     * <p>The body carries the greeting only. It used to restate the meeting ("停下与某人搭话：…"),
     * and every consumer that joins title and body - the sandbox thought bubble, the world feed,
     * memory text - then said the same thing twice ("…遇见某人，停下搭话，停下与某人搭话：…"). The
     * title already narrates the stop, so the body is what was actually said.</p>
     */
    public void publishEncounterEvent(Long projectId, String moverRef, String otherRef, String otherName,
                                      String greet, boolean stop, Long gameSecond) {
        if (projectId == null || moverRef == null) {
            return;
        }
        try {
            String other = otherName == null || otherName.isBlank()
                    ? (otherRef == null ? "路人" : otherRef) : otherName.trim();
            String said = greet == null ? "" : greet.trim();
            // Speech stays recognisable as speech once title and body are concatenated.
            String content = said.isEmpty() ? "点头致意" : "「" + said + "」";
            Long gameHour = gameSecond == null ? null : Math.floorDiv(gameSecond, 3600L);
            // Per-day idempotency: the same pair meets repeatedly during a day, and the second row
            // said exactly the same thing (41 encounters a day, 51-68% of them duplicates). One row
            // per pair per day is what a reader needs; the movement itself is untouched.
            // The pair segment is sorted so A walking past B and B walking past A land on the same
            // row: both directions narrate one meeting, and keying by direction wrote it twice.
            String dayKey = gameSecond == null ? "h" + gameHour : "d" + Math.floorDiv(gameSecond, 86400L);
            // Both were there: the mover plus the other party, when the other party is known.
            java.util.List<String> refs = new java.util.ArrayList<>();
            refs.add(moverRef);
            if (otherRef != null && !otherRef.isBlank()) {
                refs.add(otherRef);
            }
            worldEventPublishPort.publish(eventUserId(projectId), projectId,
                    new com.holzyn.actor.shared.dto.world.WorldEventCommand("move_encounter", "movement",
                            "location", encounterTitle(moverRef, other, stop), content,
                            null, gameHour,
                            "encounter:" + projectId + ":" + encounterPairKey(moverRef, otherRef)
                                    + ":" + dayKey,
                            null, refs, null, null, null, null, null, null, null));
        } catch (Exception e) {
            log.warn("[移动] 途中交互事件落库失败（隔离继续）: ref={} : {}", moverRef, e.getMessage());
        }
    }

    /**
     * Unordered pair segment of the encounter idempotency key.
     *
     * <p>Sorting the two refs collapses "A walked past B" and "B walked past A" onto one key:
     * both narrate the same meeting, and a direction-dependent key wrote it twice a day.</p>
     *
     * @param moverRef the mover
     * @param otherRef the other party (null or blank means unknown, kept as a literal)
     * @return {@code refA:refB} with refA sorted before refB
     */
    static String encounterPairKey(String moverRef, String otherRef) {
        String a = moverRef == null || moverRef.isBlank() ? "?" : moverRef;
        String b = otherRef == null || otherRef.isBlank() ? "?" : otherRef;
        return a.compareTo(b) <= 0 ? a + ":" + b : b + ":" + a;
    }

    /** Owner of an event: project owner first, then identity, then 1L. */
    private Long eventUserId(Long projectId) {
        try {
            if (projectId != null) {
                com.holzyn.actor.shared.dto.project.ProjectView project = projectPort.projectOf(projectId);
                Long owner = project == null ? null : project.userId();
                if (owner != null) {
                    return owner;
                }
            }
            return identityPort.currentUserId();
        } catch (Exception e) {
            log.debug("[移动] 事件归属 userId 解析失败（回退 1L）: {}", e.getMessage());
        }
        return 1L;
    }

    /** Scene id, null when the world has no scene row. */
    private Long sceneIdOf(Long projectId) {
        ActorSandboxScene scene = sceneRepository.findFirstByProjectIdOrderByIdAsc(projectId).orElse(null);
        return scene == null ? null : scene.getId();
    }

    /** Scene edge length, defaulting to 500 when unknown. */
    private int sceneSizeOf(Long projectId) {
        ActorSandboxScene scene = sceneRepository.findFirstByProjectIdOrderByIdAsc(projectId).orElse(null);
        return scene == null || scene.getSceneSize() == null || scene.getSceneSize() <= 0
                ? DEFAULT_SCENE_SIZE : scene.getSceneSize();
    }

    /** Truncates to a column width. */
    private String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    /** Formats a point for debug logs. */
    private String fmt(double[] p) {
        return "(" + Math.round(p[0]) + "," + Math.round(p[1]) + ")";
    }
}
