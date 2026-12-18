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

package com.holzyn.actor.ai.decision.protocol;

import com.holzyn.actor.ai.decision.DecisionRequest;
import com.holzyn.actor.ai.decision.DecisionResponse;
import com.holzyn.actor.ai.decision.DecisionState;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Batch state protocol (local-eval-batch): one request carries many states and receives all answers.
 * Accepts responses with or without execution metadata; a chat-shaped response is rejected as fallback.
 */
@Component
public class LocalEvalBatchProtocol implements DecisionProtocol {

    /** Protocol ID. */
    public static final String ID = "local-eval-batch";

    /** Default gateway path; override with evaluate-path when a deployment uses another route. */
    public static final String DEFAULT_PATH = "/local-eval/evaluate";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String defaultEvaluatePath() {
        return DEFAULT_PATH;
    }

    @Override
    public boolean batched() {
        return true;
    }

    @Override
    public String buildBody(List<DecisionState> states) {
        return new DecisionRequest(states).toJson();
    }

    @Override
    public DecisionResponse parse(String body, List<DecisionState> sent) {
        DecisionResponse strict = DecisionResponse.parse(body);
        if (strict != null) {
            return strict;
        }
        // Script-style response without execution metadata is still valid when states and answers are complete.
        return DecisionResponse.tolerantParse(body);
    }

    @Override
    public String healthPath() {
        return "/models";
    }
}
