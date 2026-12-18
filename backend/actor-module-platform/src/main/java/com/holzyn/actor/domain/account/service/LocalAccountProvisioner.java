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
import com.holzyn.actor.domain.account.repository.LocalAccountRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Inserts the local account row in a transaction of its own.
 *
 * <p>The row is created lazily on first read, while the browser opens several reads in parallel at
 * boot. Two transactions could both find nothing and both insert; the unique index on
 * {@code user_id} turns that race into a constraint violation for the loser. Running the insert
 * in {@code REQUIRES_NEW} is what keeps the loser recoverable: the violation rolls back only this
 * transaction, so the caller's transaction stays usable and can re-read the winner instead of
 * failing the request.</p>
 *
 * <p>{@code saveAndFlush} is deliberate: without it the violation would surface at the caller's
 * commit, outside the try/catch that handles the race.</p>
 *
 * <p>Module: domain/account (the single local identity row).</p>
 */
@Component
@RequiredArgsConstructor
public class LocalAccountProvisioner {

    private final LocalAccountRepository localAccountRepository;

    /**
     * Insert a fresh account row; throws when another transaction won the race.
     *
     * @param userId owning user id
     *
     * @return the inserted row
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public LocalAccount insert(long userId) {
        LocalAccount account = new LocalAccount();
        account.setUserId(userId);
        return localAccountRepository.saveAndFlush(account);
    }
}
