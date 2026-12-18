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

package com.holzyn.actor.testsupport;

import org.mockito.Mockito;
import org.mockito.invocation.InvocationOnMock;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Test-only helper that gives a hand-built service the ports it now requires.
 *
 * A port field is a hard dependency: the container always supplies one, so production code reads it
 * without null checks. A unit test that calls {@code new} and installs only the collaborators it
 * cares about would leave the rest null and fail on the first call. This helper closes that gap by
 * filling every empty port slot with a stub, so a test declares only the ports whose behaviour it
 * actually asserts and overrides those afterwards the usual way.
 *
 * The stub defaults state what an unpopulated slot means to its consumer: capability switches read
 * as off, AI gating reads as allowed, the current user reads as 1, and callbacks handed in by the
 * caller are executed. Those are the readings the consuming code was written against, so a test
 * that leaves a port alone keeps the behaviour it was written for instead of failing on a null.
 *
 * Only the contract package {@code com.holzyn.actor.shared.port} is filled; kernel contracts,
 * Spring beans and executor fields are left untouched on purpose, because a missing one of those is
 * a wiring fact a test should state explicitly.
 */
public final class PortStubs {

    /** Contract package; everything injected from here is a port with a guaranteed provider. */
    private static final String PORT_PACKAGE = "com.holzyn.actor.shared.port.";

    private static final String STUB_TEXT = "port stub of ";

    private PortStubs() {
    }

    /**
     * Fills every empty port field of the target, walking its superclasses, and returns the target
     * so a test can wrap its construction in one expression. Fields that already hold a value are
     * kept as they are, which lets a test install its own mock first and override the rest by name.
     */
    public static <T> T fill(T target) {
        if (target == null) {
            return null;
        }
        for (Class<?> type = target.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || Modifier.isFinal(field.getModifiers())) {
                    continue;
                }
                Class<?> fieldType = field.getType();
                if (!fieldType.isInterface() || !fieldType.getName().startsWith(PORT_PACKAGE)) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    if (field.get(target) == null) {
                        field.set(target, newStub(fieldType));
                    }
                } catch (ReflectiveOperationException e) {
                    throw new IllegalStateException("cannot fill port field " + field.getName(), e);
                }
            }
        }
        return target;
    }

    private static Object newStub(Class<?> type) {
        return Mockito.mock(type, Mockito.withSettings().defaultAnswer(PortStubs::answer));
    }

    /**
     * A port stub whose every answer is the neutral value: empty text, empty collection, false, zero.
     *
     * A test that describes "the provider has nothing to add" installs one of these instead of nulling
     * the field, because a null field no longer stands for any wiring state.
     */
    public static <T> T stub(Class<T> portType) {
        return portType.cast(newStub(portType));
    }

    private static Object answer(InvocationOnMock invocation) {
        String name = invocation.getMethod().getName();
        Object[] args = invocation.getArguments();
        if ("equals".equals(name) && args.length == 1) {
            return invocation.getMock() == args[0];
        }
        if ("hashCode".equals(name) && args.length == 0) {
            return System.identityHashCode(invocation.getMock());
        }
        if ("toString".equals(name) && args.length == 0) {
            return STUB_TEXT + invocation.getMethod().getDeclaringClass().getSimpleName();
        }
        // Switches whose "off" reading would silently disable the path under test.
        if ("allowsAi".equals(name) || "isActive".equals(name)) {
            return true;
        }
        if ("currentUserId".equals(name)) {
            return 1L;
        }
        Class<?> returnType = invocation.getMethod().getReturnType();
        // Callbacks: the caller expects its own body to run, so a stub never swallows it.
        for (Object arg : args) {
            if (arg instanceof Supplier<?> supplier) {
                return coerce(supplier.get(), returnType);
            }
        }
        for (Object arg : args) {
            if (arg instanceof Runnable runnable) {
                runnable.run();
                return defaultValue(returnType);
            }
        }
        Object passthrough = passthrough(args, returnType);
        return passthrough != null ? passthrough : defaultValue(returnType);
    }

    /**
     * Hands a text argument back when the method is a pure text filter over it, and the numeric argument
     * back when the method is an identity-shaped numeric transform over it (a cap lookup that takes a
     * base value and answers how much of it is allowed, for instance).
     *
     * Kept narrow on purpose: matching any argument whose type fits the return type would turn an
     * unrelated method such as {@code currentEngineGameSecond(Long projectId)} into an identity
     * function and hand the project id back as the game second.
     */
    private static Object passthrough(Object[] args, Class<?> returnType) {
        if (returnType == String.class && args.length == 1 && args[0] instanceof String text) {
            return text;
        }
        Class<?> boxed = returnType == int.class ? Integer.class
                : returnType == long.class ? Long.class : null;
        if (boxed == null) {
            return null;
        }
        Object match = null;
        for (Object arg : args) {
            if (arg != null && arg.getClass() == boxed) {
                if (match != null) {
                    return null;
                }
                match = arg;
            }
        }
        return match;
    }

    private static Object coerce(Object produced, Class<?> returnType) {
        if (produced == null) {
            return defaultValue(returnType);
        }
        if (returnType.isPrimitive()) {
            if (returnType == boolean.class && produced instanceof Boolean) {
                return produced;
            }
            if (returnType == int.class && produced instanceof Integer) {
                return produced;
            }
            if (returnType == long.class && produced instanceof Long) {
                return produced;
            }
            return defaultValue(returnType);
        }
        return returnType.isInstance(produced) ? produced : defaultValue(returnType);
    }

    private static Object defaultValue(Class<?> returnType) {
        if (returnType == void.class) {
            return null;
        }
        if (returnType == boolean.class) {
            return false;
        }
        if (returnType == int.class) {
            return 0;
        }
        if (returnType == long.class) {
            return 0L;
        }
        if (returnType == double.class) {
            return 0d;
        }
        if (returnType == float.class) {
            return 0f;
        }
        if (returnType == short.class) {
            return (short) 0;
        }
        if (returnType == byte.class) {
            return (byte) 0;
        }
        if (returnType == char.class) {
            return (char) 0;
        }
        if (returnType == String.class) {
            return "";
        }
        if (returnType == List.class) {
            return new ArrayList<>();
        }
        if (returnType == Set.class) {
            return new LinkedHashSet<>();
        }
        if (returnType == Map.class) {
            return new LinkedHashMap<>();
        }
        if (returnType == Optional.class) {
            return Optional.empty();
        }
        return null;
    }
}
