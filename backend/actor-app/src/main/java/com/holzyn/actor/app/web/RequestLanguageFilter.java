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
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Publishes the interface language of the request for the duration of the call.
 *
 * <p>The interface language used to exist only in the frontend i18n bundle, so anything the backend
 * composed itself reached an English screen in Chinese. The frontend now sends the active locale on
 * every call, and renderers read {@link RequestLanguage} instead of assuming Chinese.</p>
 *
 * <p>Three sources are accepted, in this order: the explicit {@value #LANGUAGE_HEADER} header, the
 * {@code lang} query parameter, and finally {@code Accept-Language} so a browser or curl works
 * without knowing the project header. The first tag of a browser style list is used, which is what
 * the user actually picked.</p>
 *
 * <p>Ordered ahead of the world context filter: a request rejected there (world not mounted) still
 * needs a language if anything renders a message before returning.</p>
 *
 * <p>The scope is cleared in a finally block. A leaked value would show up as one request rendering
 * in the previous request's language, which is exactly the kind of bug that only reproduces under
 * load and never in a unit test.</p>
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 20)
public class RequestLanguageFilter extends OncePerRequestFilter {

    /** Header carrying the interface language, preferred over {@code Accept-Language}. */
    public static final String LANGUAGE_HEADER = "X-Holzyn-Language";

    /** Query parameter carrying the interface language, for clients that cannot set headers. */
    public static final String LANGUAGE_PARAM = "lang";

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try (RequestLanguage.Scope ignored = RequestLanguage.scope(languageOf(request))) {
            filterChain.doFilter(request, response);
        }
    }

    /**
     * Resolves the language this request should be rendered in.
     *
     * @param request incoming request
     *
     * @return resolved language; unknown or missing values fall back to the default one
     */
    static ContentLanguage languageOf(HttpServletRequest request) {
        ContentLanguage explicit = parse(request.getHeader(LANGUAGE_HEADER));
        if (explicit != null) {
            return explicit;
        }
        ContentLanguage fromParam = parse(request.getParameter(LANGUAGE_PARAM));
        if (fromParam != null) {
            return fromParam;
        }
        ContentLanguage fromHeader = parse(firstTag(request.getHeader("Accept-Language")));
        return fromHeader == null ? ContentLanguage.DEFAULT : fromHeader;
    }

    /**
     * Parses one language tag.
     *
     * @param tag raw tag such as {@code en-US}, may be null
     *
     * @return the language, or null when the tag is blank or unrecognised
     */
    private static ContentLanguage parse(String tag) {
        if (tag == null || tag.isBlank()) {
            return null;
        }
        return ContentLanguage.find(tag.trim()).orElse(null);
    }

    /**
     * First tag of a browser style {@code Accept-Language} list.
     *
     * @param header raw header value, may be null
     *
     * @return the first tag without its quality value, or null
     */
    private static String firstTag(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        String first = header.split(",")[0];
        int quality = first.indexOf(';');
        return (quality >= 0 ? first.substring(0, quality) : first).trim();
    }
}
