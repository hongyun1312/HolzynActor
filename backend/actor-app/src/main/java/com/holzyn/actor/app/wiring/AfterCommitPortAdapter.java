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

package com.holzyn.actor.app.wiring;

import com.holzyn.actor.support.tx.AfterCommit;
import com.holzyn.actor.shared.port.kernel.AfterCommitPort;

/**
 * Transitional implementation of AfterCommitPort that forwards to the legacy common.AfterCommit.
 *
 * The method body is a single line, which looks redundant, but this layer has to exist: AfterCommit depends
 * directly on the Spring TransactionSynchronizationManager and plugins must not touch Spring transaction
 * facilities, while the decision of whether a transaction exists and whether a synchronization has to be
 * registered can only be made on the adapter side.
 */
public class AfterCommitPortAdapter implements AfterCommitPort {

    @Override
    public void runAfterCommit(String what, Runnable action) {
        AfterCommit.runAfterCommit(what, action);
    }
}
