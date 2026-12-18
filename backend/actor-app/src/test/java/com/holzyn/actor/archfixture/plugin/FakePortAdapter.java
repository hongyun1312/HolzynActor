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

package com.holzyn.actor.archfixture.plugin;

import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deliberately violating fixture: the port implementation opens a transaction on its own (design document section
 * 5.4 T2).
 *
 * Only ArchGuardMetaTest uses it, to prove that the rule "a port implementation must not open a transaction" really
 * raises an AssertionError. A rule without a meta-test is no rule at all. This is not production code, and it does not
 * take part in the class scan of ArchitectureTest (ImportOption.DoNotIncludeTests).
 */
public class FakePortAdapter {

    /** The violation point: REQUIRES_NEW inside the adapter. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void append(String value) {
        // The fixture does nothing; it only needs the annotation to reach the bytecode.
    }
}
