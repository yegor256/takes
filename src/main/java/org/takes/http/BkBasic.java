/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import lombok.EqualsAndHashCode;
import org.cactoos.bytes.BytesOf;
import org.cactoos.io.InputStreamOf;
import org.cactoos.text.FormattedText;
import org.cactoos.text.UncheckedText;
import org.takes.HttpException;
import org.takes.Request;
import org.takes.Response;
import org.takes.Take;
import org.takes.rq.RequestOf;
import org.takes.rq.RqChunk;
import org.takes.rq.RqHeaders;
import org.takes.rq.RqLengthAware;
import org.takes.rq.RqLive;
import org.takes.rq.RqWithHeaders;
import org.takes.rq.RqWithoutHeader;
import org.takes.rs.RsPrint;
import org.takes.rs.RsText;
import org.takes.rs.RsWithStatus;

/**
 * Basic back-end implementation.
 *
 * <p>This is the core back-end implementation that processes HTTP requests
 * sequentially. It reads HTTP requests from the socket's input stream,
 * processes them through a {@link Take}, and writes the responses back
 * to the socket's output stream. It also automatically adds socket-related
 * headers to each request for debugging and monitoring purposes.</p>
 *
 * <p>Key features:</p>
 * <ul>
 * <li>Handles keep-alive connections by processing multiple requests
 * on the same socket, consuming the body of each one in full so that the
 * next request is read from the start of its own request line</li>
 * <li>Automatically adds socket information headers (local/remote address
 * and port)</li>
 * <li>Provides comprehensive exception handling with appropriate HTTP
 * status codes</li>
 * <li>Handles {@link HttpException} with custom status codes</li>
 * <li>Maps {@link IllegalArgumentException} to HTTP 400 Bad Request</li>
 * <li>Maps all other exceptions to HTTP 500 Internal Server Error</li>
 * </ul>
 *
 * <p>The class is immutable and thread-safe.</p>
 *
 * @since 0.1
 */
@EqualsAndHashCode
@SuppressWarnings({"PMD.CloseInlineResourceRule", "PMD.CloseResource"})
public final class BkBasic implements Back {

    /**
     * Local address header name.
     */
    public static final String LOCALADDR = "X-Takes-LocalAddress";

    /**
     * Local port header name.
     */
    public static final String LOCALPORT = "X-Takes-LocalPort";

    /**
     * Remote address header name.
     */
    public static final String REMOTEADDR = "X-Takes-RemoteAddress";

    /**
     * Remote port header name.
     */
    public static final String REMOTEPORT = "X-Takes-RemotePort";

    /**
     * Take.
     */
    private final Take take;

    /**
     * Ctor.
     *
     * @param tks Take
     */
    public BkBasic(final Take tks) {
        this.take = tks;
    }

    @Override
    public void accept(final Socket socket) throws IOException {
        try (
            InputStream input = socket.getInputStream();
            BufferedOutputStream output = new BufferedOutputStream(
                socket.getOutputStream()
            )
        ) {
            while (this.exchange(input, socket, output)) {
                if (input.available() <= 0) {
                    break;
                }
            }
        }
    }

    private boolean exchange(final InputStream input, final Socket socket,
        final OutputStream output) throws IOException {
        boolean reusable = true;
        try {
            final Request live = BkBasic.addSocketHeaders(
                new RqLive(input),
                socket
            );
            final InputStream body = new RqChunk(
                new RqLengthAware(live)
            ).body();
            this.print(new RequestOf(live, () -> body), output);
            BkBasic.skipUnreadBody(live, body);
        } catch (final HttpException ex) {
            new RsPrint(BkBasic.failure(ex, ex.code())).print(output);
            output.flush();
            BkBasic.linger(input);
            reusable = false;
        }
        output.flush();
        return reusable;
    }

    private static void skipUnreadBody(final Request req,
        final InputStream body) throws IOException {
        final RqHeaders headers = new RqHeaders.Base(req);
        if (
            headers.header("Content-Length").iterator().hasNext()
                || headers.header("Transfer-Encoding").iterator().hasNext()
        ) {
            final byte[] buf = new byte[8192];
            int count = body.read(buf);
            while (count >= 0) {
                count = body.read(buf);
            }
        }
    }

    private static void linger(final InputStream input) throws IOException {
        final byte[] buf = new byte[8192];
        long total = 0L;
        while (total < 64L * 1024L && input.available() > 0) {
            final int read = input.read(buf);
            if (read < 0) {
                break;
            }
            total += read;
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private void print(final Request req, final OutputStream output)
        throws IOException {
        Response handled;
        try {
            handled = this.take.act(req);
        } catch (final HttpException ex) {
            handled = BkBasic.failure(ex, ex.code());
        } catch (final IllegalArgumentException ex) {
            handled = BkBasic.failure(
                ex,
                HttpURLConnection.HTTP_BAD_REQUEST
            );
        // @checkstyle IllegalCatchCheck (1 line)
        } catch (final Throwable ex) {
            handled = BkBasic.failure(
                ex,
                HttpURLConnection.HTTP_INTERNAL_ERROR
            );
        }
        new RsPrint(handled).print(output);
    }

    private static Response failure(final Throwable err, final int code) {
        return new RsWithStatus(
            new RsText(
                new InputStreamOf(
                    new BytesOf(err)
                )
            ),
            code
        );
    }

    private static Request addSocketHeaders(final Request req,
        final Socket socket) {
        return new RqWithHeaders(
            new RqWithoutHeader(
                new RqWithoutHeader(
                    new RqWithoutHeader(
                        new RqWithoutHeader(req, BkBasic.LOCALADDR),
                        BkBasic.LOCALPORT
                    ),
                    BkBasic.REMOTEADDR
                ),
                BkBasic.REMOTEPORT
            ),
            new UncheckedText(
                new FormattedText(
                    "%s: %s",
                    BkBasic.LOCALADDR,
                    socket.getLocalAddress().getHostAddress()
                )
            ).asString(),
            new UncheckedText(
                new FormattedText(
                    "%s: %d", BkBasic.LOCALPORT, socket.getLocalPort()
                )
            ).asString(),
            new UncheckedText(
                new FormattedText(
                    "%s: %s",
                    BkBasic.REMOTEADDR,
                    socket.getInetAddress().getHostAddress()
                )
            ).asString(),
            new UncheckedText(
                new FormattedText(
                    "%s: %d", BkBasic.REMOTEPORT, socket.getPort()
                )
            ).asString()
        );
    }
}
