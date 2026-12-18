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

package com.holzyn.actor.app.web;

import com.holzyn.actor.shared.i18n.RequestLanguage;
import com.holzyn.actor.shared.view.ContentLanguage;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * The interface language channel.
 *
 * <p>The backend composes some text itself, so the locale has to arrive with the request. Three
 * sources are accepted and the scope must be gone once the request ends: a leaked value renders the
 * next request in the previous one's language, which never shows up in a single-request test.</p>
 */
class RequestLanguageFilterTest {

    private final RequestLanguageFilter filter = new RequestLanguageFilter();

    @AfterEach
    void clear() {
        RequestLanguage.clear();
    }

    @Test
    @DisplayName("Explicit header wins and reaches the handler")
    void headerIsPublished() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/worlds");
        request.addHeader(RequestLanguageFilter.LANGUAGE_HEADER, "en-US");

        assertEquals(ContentLanguage.EN_US, languageSeenByHandler(request));
    }

    @Test
    @DisplayName("Query parameter is accepted for clients that cannot set headers")
    void queryParameterIsAccepted() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/worlds");
        request.setParameter(RequestLanguageFilter.LANGUAGE_PARAM, "en");

        assertEquals(ContentLanguage.EN_US, languageSeenByHandler(request));
    }

    @Test
    @DisplayName("Accept-Language is the fallback, first tag only")
    void acceptLanguageIsFallback() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/worlds");
        request.addHeader("Accept-Language", "en-GB,en;q=0.9,zh-CN;q=0.8");

        assertEquals(ContentLanguage.EN_US, languageSeenByHandler(request));
    }

    @Test
    @DisplayName("Explicit header beats Accept-Language")
    void headerBeatsAcceptLanguage() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/worlds");
        request.addHeader("Accept-Language", "en-US");
        request.addHeader(RequestLanguageFilter.LANGUAGE_HEADER, "zh-CN");

        assertEquals(ContentLanguage.ZH_CN, languageSeenByHandler(request));
    }

    @Test
    @DisplayName("No hint at all falls back to the default language")
    void defaultsWhenNothingIsSent() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/worlds");

        assertEquals(ContentLanguage.ZH_CN, languageSeenByHandler(request));
    }

    @Test
    @DisplayName("Nonsense values do not leak into the scope")
    void nonsenseFallsBack() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/worlds");
        request.addHeader(RequestLanguageFilter.LANGUAGE_HEADER, "klingon");

        assertEquals(ContentLanguage.ZH_CN, languageSeenByHandler(request));
    }

    @Test
    @DisplayName("The scope is cleared once the request finishes")
    void scopeIsClearedAfterwards() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/worlds");
        request.addHeader(RequestLanguageFilter.LANGUAGE_HEADER, "en-US");

        languageSeenByHandler(request);

        assertNull(RequestLanguage.current(), "a leaked language would render the next request wrongly");
    }

    private ContentLanguage languageSeenByHandler(MockHttpServletRequest request) throws Exception {
        AtomicReference<ContentLanguage> seen = new AtomicReference<>();
        FilterChain chain = (req, res) -> seen.set(RequestLanguage.current());
        filter.doFilter(request, new MockHttpServletResponse(), chain);
        return seen.get();
    }
}
