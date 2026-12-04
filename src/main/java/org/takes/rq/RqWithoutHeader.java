/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rq;

import lombok.EqualsAndHashCode;
import org.cactoos.iterable.Filtered;
import org.takes.Request;

/**
 * Request decorator that removes all instances of a specific header.
 *
 * <p>This decorator filters out all headers with the specified name from
 * the original request. The comparison is case-insensitive, following
 * HTTP header naming conventions. The name of a head line is taken the way
 * {@link RqHeaders} reads it: everything before the first colon, trimmed,
 * so {@code "Name : value"} is removed as well.</p>
 *
 * <p>The class is immutable and thread-safe.</p>
 *
 * @since 0.8
 */
@EqualsAndHashCode(callSuper = true)
public final class RqWithoutHeader extends RqWrap {

    /**
     * Ctor.
     *
     * @param req Original request
     * @param name Header name
     */
    public RqWithoutHeader(final Request req, final CharSequence name) {
        super(
            new RequestOf(
                () -> new Filtered<>(
                    header -> !RqWithoutHeader.named(header, name),
                    req.head()
                ),
                req
            )
        );
    }

    private static boolean named(final String line, final CharSequence name) {
        final int colon = line.indexOf(':');
        return colon >= 0
            && line.substring(0, colon).trim().equalsIgnoreCase(
                name.toString().trim()
            );
    }
}
