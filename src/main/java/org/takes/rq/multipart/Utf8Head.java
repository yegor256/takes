/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rq.multipart;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import org.takes.Request;

/**
 * Request with the head lines of the origin re-decoded from the
 * ISO-8859-1 octets {@link org.takes.rq.RqLive} produces back to
 * UTF-8 text. The body is not touched.
 *
 * @since 2.0
 */
final class Utf8Head implements Request {

    /**
     * Origin request.
     */
    private final Request origin;

    /**
     * Ctor.
     *
     * @param req Origin request
     */
    Utf8Head(final Request req) {
        this.origin = req;
    }

    @Override
    public Iterable<String> head() throws IOException {
        final Collection<String> head = new ArrayList<>(0);
        for (final String line : this.origin.head()) {
            head.add(
                new String(
                    line.getBytes(StandardCharsets.ISO_8859_1),
                    StandardCharsets.UTF_8
                )
            );
        }
        return head;
    }

    @Override
    public InputStream body() throws IOException {
        return this.origin.body();
    }
}
