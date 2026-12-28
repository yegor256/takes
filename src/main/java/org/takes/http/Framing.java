/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;
import org.cactoos.Scalar;
import org.takes.Request;
import org.takes.rq.RqHeaders;

/**
 * Decision whether a request tells without doubt where its body ends.
 *
 * <p>The next request of a kept connection starts right after the body
 * of the current one, so a back-end may keep a connection only when it
 * knows where that body ends, and knows it in the same way as any proxy
 * standing in front of it. The framing is sound when the request has no
 * body at all, a single Content-Length made of digits alone, or a single
 * Transfer-Encoding equal to chunked, and never both. Anything else is
 * ambiguous, or cannot be decoded here, and must not be followed by
 * another request on the same connection.</p>
 *
 * @since 1.20
 * @todo #1748:30min Answer 400 Bad Request to a request with ambiguous
 *  framing: several Content-Length headers, a Content-Length that is not
 *  a plain number, or Content-Length together with Transfer-Encoding.
 *  For now such a request is served and the connection is closed after
 *  it, while RFC 9112, section 6.3, asks to reject it.
 * @todo #1748:30min Answer 501 Not Implemented to a request whose
 *  Transfer-Encoding is not exactly chunked. RqChunk decodes chunked
 *  alone, so "gzip, chunked" hands the take the raw stream as a body
 *  that has no end. For now such a request is served and the connection
 *  is closed after it, two seconds later at most.
 */
final class Framing implements Scalar<Boolean> {

    /**
     * Length made of digits alone, small enough to be a long.
     */
    private static final Pattern NUMBER = Pattern.compile("\\d{1,18}");

    /**
     * Request to look at.
     */
    private final Request request;

    /**
     * Ctor.
     *
     * @param req Request to look at
     */
    Framing(final Request req) {
        this.request = req;
    }

    @Override
    public Boolean value() throws IOException {
        final RqHeaders headers = new RqHeaders.Base(this.request);
        final List<String> lengths = headers.header("Content-Length");
        final List<String> codings = headers.header("Transfer-Encoding");
        final boolean sound;
        if (codings.isEmpty()) {
            sound = lengths.isEmpty() || lengths.size() == 1
                && Framing.NUMBER.matcher(lengths.get(0)).matches();
        } else {
            sound = lengths.isEmpty() && codings.size() == 1
                && "chunked".equalsIgnoreCase(codings.get(0));
        }
        return sound;
    }
}
