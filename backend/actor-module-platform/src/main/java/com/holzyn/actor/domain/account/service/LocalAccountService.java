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

package com.holzyn.actor.domain.account.service;

import com.holzyn.actor.domain.account.entity.LocalAccount;
import com.holzyn.actor.shared.util.PromptSections;
import com.holzyn.actor.domain.account.repository.LocalAccountRepository;
import com.holzyn.actor.domain.account.vo.LocalAccountVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Local account of the single-user installation.
 *
 * <p>Owns the one account row: read it (creating an empty one on first read), update it, and mark
 * the first-run wizard as done. It also renders the account as the "about the user" block handed to
 * NPC dialogue prompts.</p>
 *
 * <p>Every field is optional. The row is keyed by {@link #LOCAL_USER_ID} and the database holds at
 * most one row per user; concurrent first reads are resolved by
 * {@link LocalAccountProvisioner}, not by rebuilding the row here.</p>
 *
 * <p>Module: domain/account (local identity shared by every world).</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocalAccountService {

    /** Fixed id of the local single user, matching the demo user of the retired {@code sys_user} table. */
    public static final long LOCAL_USER_ID = 1L;

    private final LocalAccountRepository localAccountRepository;

    private final LocalAccountProvisioner localAccountProvisioner;

    /**
     * Read the account, creating an empty row when none exists.
     *
     * <p>The lazy insert is race safe: a parallel first read may have inserted the row, and the
     * unique user index rejects the duplicate. The loser then re-reads the winner instead of
     * failing the request with a 500.</p>
     *
     * @return account entity (never null)
     */
    @Transactional
    public LocalAccount getOrCreate() {
        LocalAccount existing = localAccountRepository.findByUserId(LOCAL_USER_ID).orElse(null);
        if (existing != null) {
            return existing;
        }
        try {
            return localAccountProvisioner.insert(LOCAL_USER_ID);
        } catch (DataIntegrityViolationException e) {
            log.debug("Local account insert lost the first-read race; reading the winner back: {}", e.getMessage());
        }
        return localAccountRepository.findByUserId(LOCAL_USER_ID).orElseThrow(() -> new IllegalStateException(
                "Local account row is neither readable nor insertable after a provisioning race"));
    }

    /**
     * Read the account under a row lock, creating an empty row when none exists.
     *
     * <p>Used by the flags that rewrite the whole row ({@code guide_completed},
     * {@code layout_tour_seen}). Two of them are written at almost the same moment when the wizard
     * finishes, and without the lock the later writer overwrites the earlier one with a stale copy
     * (measured: {@code guide_completed=1} was reset to {@code 0} by the trailing
     * {@code layout_tour_seen} write).</p>
     *
     * @return account entity with the row locked (never null)
     */
    @Transactional
    public LocalAccount getOrCreateForUpdate() {
        LocalAccount existing = localAccountRepository.findByUserIdForUpdate(LOCAL_USER_ID).orElse(null);
        if (existing != null) {
            return existing;
        }
        try {
            return localAccountProvisioner.insert(LOCAL_USER_ID);
        } catch (DataIntegrityViolationException e) {
            log.debug("Local account insert lost the first-write race; locking the winner row: {}", e.getMessage());
        }
        return localAccountRepository.findByUserIdForUpdate(LOCAL_USER_ID).orElseThrow(() -> new IllegalStateException(
                "Local account row is neither lockable nor insertable after a provisioning race"));
    }

    /**
     * Read the account without creating it.
     *
     * <p>Read-only callers (NPC context injection) must not turn a display into a write.</p>
     *
     * @return account entity, or null when the machine never finished a first run
     */
    @Transactional(readOnly = true)
    public LocalAccount find() {
        return localAccountRepository.findByUserId(LOCAL_USER_ID).orElse(null);
    }

    /**
     * Save the account (upsert; a missing row is created first).
     *
     * <p>Null keeps the stored value, empty string clears the field: the request body cannot tell
     * "not sent" from "sent empty" otherwise. The columns maintained by their own endpoints
     * ({@code last_project_id}, {@code guide_completed}, {@code layout_tour_seen}) are deliberately
     * not written here, so a settings save cannot reset them.</p>
     *
     * @param vo request body; its {@code userId} is ignored and the local user id is always written
     *
     * @return saved view
     */
    @Transactional
    public LocalAccountVO save(LocalAccountVO vo) {
        LocalAccount account = getOrCreate();
        if (vo.getNickname() != null) account.setNickname(vo.getNickname());
        if (vo.getAvatarUrl() != null) account.setAvatarUrl(vo.getAvatarUrl());
        if (vo.getSignature() != null) account.setSignature(vo.getSignature());
        if (vo.getIdentity() != null) account.setIdentity(vo.getIdentity());
        if (vo.getOccupation() != null) account.setOccupation(vo.getOccupation());
        if (vo.getHobbies() != null) account.setHobbies(vo.getHobbies());
        if (vo.getTaboos() != null) account.setTaboos(vo.getTaboos());
        if (vo.getProfileText() != null) account.setProfileText(vo.getProfileText());
        if (vo.getOnboarded() != null) account.setOnboarded(vo.getOnboarded());
        return toVO(localAccountRepository.save(account));
    }

    /**
     * Record the project the user was last in, so a restart can open it directly.
     *
     * <p>Write-only by design: returning to the gallery does not clear it, and a project that no
     * longer exists is handled by the client falling back to the gallery.</p>
     *
     * @param projectId project id (null is reserved for a future explicit clear)
     *
     * @return saved view
     */
    @Transactional
    public LocalAccountVO setLastProject(Long projectId) {
        LocalAccount account = getOrCreate();
        account.setLastProjectId(projectId);
        return toVO(localAccountRepository.save(account));
    }

    /**
     * Mark the first-run wizard as finished.
     *
     * @return saved view
     */
    @Transactional
    public LocalAccountVO markOnboarded() {
        LocalAccount account = getOrCreate();
        account.setOnboarded(1);
        return toVO(localAccountRepository.save(account));
    }

    /**
     * Whether the first-run wizard was finished.
     *
     * @return true when finished
     */
    @Transactional(readOnly = true)
    public boolean isOnboarded() {
        LocalAccount account = find();
        return account != null && Integer.valueOf(1).equals(account.getOnboarded());
    }

    /**
     * Mark the seven-step newcomer guide as finished; skipping counts as finishing.
     *
     * <p>Single write entry: the guide calls this from its finish and skip actions, and the flag has
     * to survive restarts and window ports, which local storage does not.</p>
     *
     * @return saved view
     */
    @Transactional
    public LocalAccountVO markGuideCompleted() {
        LocalAccount account = getOrCreateForUpdate();
        account.setGuideCompleted(1);
        account.setGuideCompletedAt(LocalDateTime.now());
        return toVO(localAccountRepository.save(account));
    }

    /**
     * Reset the newcomer guide flag so the tutorial centre can replay it.
     *
     * @return saved view
     */
    @Transactional
    public LocalAccountVO resetGuide() {
        LocalAccount account = getOrCreateForUpdate();
        account.setGuideCompleted(0);
        account.setGuideCompletedAt(null);
        return toVO(localAccountRepository.save(account));
    }

    /**
     * Whether the newcomer guide was finished or skipped; the persisted authority across restarts.
     *
     * @return true when finished
     */
    @Transactional(readOnly = true)
    public boolean isGuideCompleted() {
        LocalAccount account = find();
        return account != null && Integer.valueOf(1).equals(account.getGuideCompleted());
    }

    /**
     * Mark the guided tour as seen.
     *
     * <p>Kept server side because the desktop window origin (including its random port) changes per
     * launch, and local storage is per origin: a local flag replays the tour on every start, and it
     * also collides with the newcomer guide.</p>
     *
     * @return saved view
     */
    @Transactional
    public LocalAccountVO markLayoutTourSeen() {
        LocalAccount account = getOrCreateForUpdate();
        account.setLayoutTourSeen(1);
        return toVO(localAccountRepository.save(account));
    }

    /**
     * Reset the guided tour flag so settings or the tutorial centre can replay it.
     *
     * @return saved view
     */
    @Transactional
    public LocalAccountVO resetLayoutTourSeen() {
        LocalAccount account = getOrCreateForUpdate();
        account.setLayoutTourSeen(0);
        return toVO(localAccountRepository.save(account));
    }

    /**
     * Render the account as the block injected into NPC dialogue prompts.
     *
     * <p>Only the fields the user filled in are written; an empty account contributes nothing
     * rather than an empty heading.</p>
     *
     * @return prompt block, or an empty string when every field is blank
     */
    @Transactional(readOnly = true)
    public String renderNpcProfile() {
        LocalAccount a = find();
        if (a == null) return "";
        StringBuilder sb = new StringBuilder();
        if (isNotBlank(a.getIdentity())) sb.append("Identity: ").append(a.getIdentity()).append("\n");
        if (isNotBlank(a.getOccupation())) sb.append("Occupation: ").append(a.getOccupation()).append("\n");
        if (isNotBlank(a.getHobbies())) sb.append("Interests: ").append(a.getHobbies()).append("\n");
        if (isNotBlank(a.getTaboos())) sb.append("Taboo (never raise it or trespass on it): ")
                .append(a.getTaboos()).append("\n");
        if (isNotBlank(a.getProfileText())) sb.append("Profile: ").append(a.getProfileText()).append("\n");
        String text = sb.toString().trim();
        if (text.isEmpty()) return "";
        return PromptSections.ABOUT_USER + "\n" + text;
    }

    /**
     * Map the entity onto the view object returned by the API.
     *
     * @param account account entity (nullable)
     *
     * @return view object, or null for a null entity
     */
    public LocalAccountVO toVO(LocalAccount account) {
        if (account == null) return null;
        LocalAccountVO vo = new LocalAccountVO();
        vo.setId(account.getId());
        vo.setUserId(account.getUserId());
        vo.setNickname(account.getNickname());
        vo.setAvatarUrl(account.getAvatarUrl());
        vo.setSignature(account.getSignature());
        vo.setIdentity(account.getIdentity());
        vo.setOccupation(account.getOccupation());
        vo.setHobbies(account.getHobbies());
        vo.setTaboos(account.getTaboos());
        vo.setProfileText(account.getProfileText());
        vo.setOnboarded(account.getOnboarded());
        vo.setLastProjectId(account.getLastProjectId());
        vo.setGuideCompleted(account.getGuideCompleted());
        vo.setGuideCompletedAt(account.getGuideCompletedAt());
        vo.setLayoutTourSeen(account.getLayoutTourSeen());
        vo.setCreatedAt(account.getCreatedAt());
        vo.setUpdatedAt(account.getUpdatedAt());
        return vo;
    }

    /** True when the text carries content (null and blank both count as empty). */
    private boolean isNotBlank(String s) {
        return s != null && !s.isBlank();
    }
}
