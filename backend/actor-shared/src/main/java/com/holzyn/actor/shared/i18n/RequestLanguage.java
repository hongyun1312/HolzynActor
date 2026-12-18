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

package com.holzyn.actor.shared.i18n;

import com.holzyn.actor.shared.view.ContentLanguage;

/**
 * The interface language of the request being served.
 *
 * <p>Until this existed the interface language lived only in the frontend i18n bundle, so every
 * sentence the backend composed itself - workflow names, step labels, status badges - reached an
 * English screen as Chinese. The filter parses the language header once per request and publishes it
 * here; renderers ask this class instead of assuming Chinese.</p>
 *
 * <p>Thread bound, because a request is a thread. Long running work that outlives the request (world
 * initialisation, the engine tick) must publish its own scope with {@link #scope}: the request thread
 * is long gone by the time it renders anything.</p>
 *
 * <p>Module: shared (vocabulary)</p>
 */
public final class RequestLanguage {

    private static final ThreadLocal<ContentLanguage> CURRENT = new ThreadLocal<>();

    private RequestLanguage() {
    }

    /**
     * Language currently in scope.
     *
     * @return the language, or null when nothing is in scope
     */
    public static ContentLanguage current() {
        return CURRENT.get();
    }

    /**
     * Language to render in, with a fallback for callers that know the world's own language.
     *
     * @param fallback language to use when nothing is in scope (may be null)
     *
     * @return a resolved language, never null
     */
    public static ContentLanguage resolve(ContentLanguage fallback) {
        ContentLanguage scoped = CURRENT.get();
        return scoped != null ? scoped : LocalizedText.resolve(fallback);
    }

    /**
     * Publishes the language for the current thread.
     *
     * @param language language to publish; null clears the scope
     */
    public static void set(ContentLanguage language) {
        if (language == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(language);
        }
    }

    /** Clears the scope; called from the request filter's finally block. */
    public static void clear() {
        CURRENT.remove();
    }

    /**
     * Scoped publication that restores the previous value on close.
     *
     * <p>Nesting matters: a request thread may call into work that publishes the world's language,
     * and closing that inner scope must not silently drop the outer one.</p>
     *
     * @param language language to publish for the duration of the block
     *
     * @return scope to close in a try-with-resources block
     */
    public static Scope scope(ContentLanguage language) {
        return new Scope(CURRENT.get(), language);
    }

    /** Restores the language that was in scope before the block. */
    public static final class Scope implements AutoCloseable {

        private final ContentLanguage previous;

        private Scope(ContentLanguage previous, ContentLanguage language) {
            this.previous = previous;
            set(language);
        }

        @Override
        public void close() {
            set(previous);
        }
    }
}
