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

package com.holzyn.actor.domain.dialogue.api;

import com.holzyn.actor.domain.dialogue.service.ReplySuggestionService;
import com.holzyn.actor.domain.dialogue.vo.ReplySuggestionVO;
import com.holzyn.actor.shared.error.BizException;
import com.holzyn.actor.shared.error.R;
import com.holzyn.actor.shared.port.IdentityPort;
import com.holzyn.actor.shared.port.project.ProjectPort;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Player reply candidates for the four conversation entry points.
 *
 * <p>Two shapes, one contract: talk sessions are addressed by project plus session id, chat-page
 * conversations by conversation id alone (their owner check lives in the conversation service).
 * GET returns what is already stored, POST generates and replaces the stored batch, so reopening a
 * conversation never spends tokens twice and the refresh button reuses the same endpoint.
 *
 * <p>The controller owns no table and no prompt: it resolves the caller and delegates, which keeps
 * the dialogue module's single write entries (message service and P125) intact.
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReplySuggestionController {

    /** Candidate generator. */
    private final ReplySuggestionService suggestionService;

    /** Current user (P16). */
    private final IdentityPort currentUserProvider;

    /** Project access check (P17). */
    private final ProjectPort projectPort;

    /**
     * Stored candidates for the last character turn of a talk session (no AI call).
     *
     * @param projectId project id
     *
     * @param sessionId talk session id
     *
     * @return stored batch, or an empty one
     */
    @GetMapping("/worlds/{projectId}/dialogue/sessions/{sessionId}/suggestions")
    public R<ReplySuggestionVO> dialogueLatest(@PathVariable("projectId") Long projectId,
                                               @PathVariable("sessionId") Long sessionId) {
        requireProject(projectId);
        return R.ok(suggestionService.latestForDialogue(projectId, sessionId));
    }

    /**
     * Generate (or refresh) candidates for the last character turn of a talk session.
     *
     * @param projectId project id
     *
     * @param sessionId talk session id
     *
     * @return the freshly stored batch
     */
    @PostMapping("/worlds/{projectId}/dialogue/sessions/{sessionId}/suggestions")
    public R<ReplySuggestionVO> dialogueGenerate(@PathVariable("projectId") Long projectId,
                                                 @PathVariable("sessionId") Long sessionId) {
        requireProject(projectId);
        return R.ok(suggestionService.suggestForDialogue(projectId, currentUserProvider.currentUserId(), sessionId));
    }

    /**
     * Stored candidates for the last character turn of a conversation (no AI call).
     *
     * @param id conversation id
     *
     * @return stored batch, or an empty one
     */
    @GetMapping("/conversations/{id}/suggestions")
    public R<ReplySuggestionVO> conversationLatest(@PathVariable("id") Long id) {
        return R.ok(suggestionService.latestForConversation(currentUserProvider.currentUserId(), id));
    }

    /**
     * Generate (or refresh) candidates for the last character turn of a conversation.
     *
     * @param id conversation id
     *
     * @return the freshly stored batch
     */
    @PostMapping("/conversations/{id}/suggestions")
    public R<ReplySuggestionVO> conversationGenerate(@PathVariable("id") Long id) {
        return R.ok(suggestionService.suggestForConversation(currentUserProvider.currentUserId(), id));
    }

    /** Project must belong to the current user; the session lookup alone would miss that check. */
    private void requireProject(Long projectId) {
        Long userId = currentUserProvider.currentUserId();
        if (!projectPort.existsForUser(projectId, userId)) {
            throw new BizException(404, "项目不存在或无权访问");
        }
    }
}
