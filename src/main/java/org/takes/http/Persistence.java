/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.cactoos.Scalar;
import org.takes.HttpException;
import org.takes.Request;
import org.takes.Response;
import org.takes.rq.RqHeaders;
import org.takes.rq.RqRequestLine;
import org.takes.rs.RsHeaders;
import org.takes.rs.RsStatus;

/**
 * Decision whether a connection stays open after an exchange.
 *
 * <p>A back-end may read the next request from the same connection only
 * when both peers agreed to keep it and the client can tell where the
 * response ends. The connection persists by default for HTTP/1.1, only
 * on explicit keep-alive for HTTP/1.0, never when either side asked to
 * close it, never after a HEAD request, whose response is still printed
 * with a body the client does not read, never after a request that does
 * not tell without doubt where its body ends, never when the response
 * declares a transfer coding, which nothing here verifies, and never
 * when the response carries no length and is delimited by the end of the
 * connection.
 * Anything the parsers of takes reject means close, so an odd request
 * never keeps a connection by accident.</p>
 *
 * @since 1.20
 * @todo #1748:30min Keep the connection open after a response without a
 *  body length, such as RsRedirect, RsEmpty or RsWithStatus, by adding
 *  Content-Length: 0 when the body is known to be empty, or by encoding
 *  the body as chunked in the back-end otherwise.
 * @todo #1748:30min Keep the connection open after a response that
 *  declares Transfer-Encoding itself. It is refused for now, since
 *  nothing checks that the body is encoded as declared: TkProxy copies
 *  Transfer-Encoding: chunked from upstream while sending a body already
 *  decoded, next to a Content-Length. Check the chunked framing of such
 *  a body in Delivery, which prints it as it is and never takes it for
 *  exact, then let delimited() accept it.
 * @todo #1748:30min Close the connection when the response has no head
 *  at all. RsStatus.Base throws NoSuchElementException on an empty head,
 *  which value() does not catch, so the connection drops without any
 *  response instead of being treated as non-persistent.
 * @todo #1748:30min Send no body in response to a HEAD request. RsPrint
 *  writes the body whatever the method, so a reused connection would
 *  fall out of step, which is why a HEAD request closes it for now. Once
 *  the body is left out, let HEAD keep the connection.
 */
final class Persistence implements Scalar<Boolean> {

    /**
     * Header token, anything between commas.
     */
    private static final Pattern TOKEN = Pattern.compile("[^,]+");

    /**
     * Request that was answered.
     */
    private final Request request;

    /**
     * Response that answers it.
     */
    private final Response response;

    /**
     * Ctor.
     *
     * @param req Request that was answered
     * @param res Response that answers it
     */
    Persistence(final Request req, final Response res) {
        this.request = req;
        this.response = res;
    }

    @Override
    public Boolean value() throws IOException {
        boolean persistent;
        try {
            final Collection<String> asked = Persistence.tokens(
                new RqHeaders.Base(this.request).header("Connection")
            );
            final RqRequestLine line = new RqRequestLine.Base(this.request);
            if (asked.contains("close")
                || "HEAD".equals(line.method())
                || Persistence.tokens(
                    new RsHeaders.Base(this.response).header("Connection")
                ).contains("close")
                || !this.framed()) {
                persistent = false;
            } else {
                final String version = line.version();
                persistent = "HTTP/1.1".equals(version)
                    || "HTTP/1.0".equals(version)
                    && asked.contains("keep-alive");
            }
        } catch (final HttpException | IllegalArgumentException ex) {
            persistent = false;
        }
        return persistent;
    }

    private boolean framed() throws IOException {
        return new Framing(this.request).value() && this.delimited();
    }

    private boolean delimited() throws IOException {
        final RsHeaders headers = new RsHeaders.Base(this.response);
        final int status = new RsStatus.Base(this.response).status();
        return headers.header("Transfer-Encoding").isEmpty()
            && (!headers.header("Content-Length").isEmpty()
            || status == HttpURLConnection.HTTP_NO_CONTENT
            || status == HttpURLConnection.HTTP_NOT_MODIFIED);
    }

    private static Collection<String> tokens(final Iterable<String> values) {
        final Collection<String> found = new HashSet<>(0);
        for (final String value : values) {
            final Matcher token = Persistence.TOKEN.matcher(value);
            while (token.find()) {
                found.add(token.group().trim().toLowerCase(Locale.ENGLISH));
            }
        }
        return found;
    }
}
