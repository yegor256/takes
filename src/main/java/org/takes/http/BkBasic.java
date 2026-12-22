/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.net.SocketTimeoutException;
import lombok.EqualsAndHashCode;
import org.takes.HttpException;
import org.takes.Request;
import org.takes.Response;
import org.takes.Take;
import org.takes.rq.HeadOnce;
import org.takes.rq.RequestOf;
import org.takes.rq.RqChunk;
import org.takes.rq.RqHeaders;
import org.takes.rq.RqLengthAware;
import org.takes.rq.RqLive;
import org.takes.rq.RqWithHeader;
import org.takes.rs.RsPrint;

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
 * <li>Serves one request per connection when built from a take alone:
 * every response carries {@code Connection: close}</li>
 * <li>Keeps connections open when built with an idle timeout: it then
 * waits for the next request on the same socket, consuming the body of
 * each one in full so that the next request is read from the start of
 * its own request line, and answers with {@code Connection: keep-alive}
 * and, from one second on, {@code Keep-Alive: timeout=N} in whole
 * seconds; the connection ends when the client closes or resets it, when
 * the exchange cannot persist, in which case the response carries
 * {@code Connection: close}, or when no request starts within the idle
 * timeout</li>
 * <li>Applies the idle timeout only to the wait for the first byte of a
 * next request on a kept connection; the first request of a connection,
 * and then every head and body, are read under the socket's own read
 * timeout, so a slow client is treated as it always was and slow
 * uploads are not cut short</li>
 * <li>Answers 408 Request Timeout and closes the connection only when
 * the socket's own read timeout expires in the middle of a request
 * head</li>
 * <li>Closes at once after an exchange that does not persist: it first
 * reads what is left of the declared request body, for two seconds at
 * most, and drops the bytes already received, so the response is not
 * lost to a TCP reset, but it does not wait for the client</li>
 * <li>Lingers only when a request could not be read: it then shuts its
 * output down and reads until the client closes, for two seconds at
 * most</li>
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
 * @todo #1748:30min Bound the total time spent reading a request head.
 *  Once its first byte arrives, the head is read only under the socket's
 *  own read timeout, which is zero, meaning forever, by default, and
 *  which limits each single read anyway, so a client sending one byte at
 *  a time keeps the connection busy forever. Answer 408 and close once
 *  the whole head takes longer than a fixed budget.
 * @todo #1748:30min Close with lingering when ready() gives up on an idle
 *  connection. A request arriving at the very moment the idle timeout
 *  expires is now lost with a TCP reset instead of being drained.
 * @todo #1748:30min Protect the last response from a TCP reset when the
 *  client keeps sending after Connection: close. The back discards only
 *  the bytes already received before closing, so a request pipelined a
 *  moment later makes the kernel reset the connection, and the client
 *  may lose the response it has not read yet.
 */
@EqualsAndHashCode
@SuppressWarnings("PMD.CloseResource")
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
     * How long to wait for the next request, in milliseconds.
     */
    private final int idle;

    /**
     * Whether a connection may serve more than one request.
     */
    private final boolean keep;

    /**
     * Ctor.
     *
     * <p>The back never reuses a connection: every response tells the
     * client to close it.</p>
     *
     * @param tks Take
     */
    public BkBasic(final Take tks) {
        this(tks, 0, false);
    }

    /**
     * Ctor.
     *
     * <p>The back keeps a connection open whenever both peers can, and
     * waits for each next request up to the given time.</p>
     *
     * @param tks Take
     * @param msec How long to wait for the next request, in milliseconds,
     *  at least one
     * @since 1.20
     */
    public BkBasic(final Take tks, final int msec) {
        this(tks, BkBasic.positive(msec), true);
    }

    /**
     * Ctor.
     *
     * @param tks Take
     * @param msec How long to wait for the next request, in milliseconds
     * @param persistent Whether a connection may serve more than one request
     */
    private BkBasic(final Take tks, final int msec, final boolean persistent) {
        this.take = tks;
        this.idle = msec;
        this.keep = persistent;
    }

    @Override
    public void accept(final Socket socket) throws IOException {
        try (
            PushbackInputStream input = new PushbackInputStream(
                socket.getInputStream()
            );
            BufferedOutputStream output = new BufferedOutputStream(
                socket.getOutputStream()
            )
        ) {
            boolean open = BkBasic.peeked(input);
            while (open) {
                open = this.exchange(input, socket, output)
                    && this.ready(input, socket);
            }
        }
    }

    private static int positive(final int msec) {
        if (msec < 1) {
            throw new IllegalArgumentException(
                String.format(
                    "Idle timeout must be positive, got %d ms", msec
                )
            );
        }
        return msec;
    }

    private boolean exchange(final PushbackInputStream input,
        final Socket socket, final OutputStream output) throws IOException {
        boolean reusable;
        try {
            final Request live = new HeadOnce(BkBasic.live(input, socket));
            final InputStream body = new RqChunk(
                new RqLengthAware(live)
            ).body();
            final Response response = new RsHeadOnce(
                this.response(new RequestOf(live, () -> body))
            );
            reusable = this.keep
                && new Persistence(live, response).value();
            if (reusable) {
                new RsPrint(new RsKeeping(response, this.idle))
                    .print(output);
            } else {
                new RsPrint(new RsClosing(response)).print(output);
            }
            output.flush();
            if (reusable) {
                reusable = BkBasic.skipped(live, body, input, socket);
            } else {
                BkBasic.finish(live, body, input, socket);
            }
        } catch (final HttpException ex) {
            new RsPrint(
                new RsClosing(new RsFault(ex, ex.code()))
            ).print(output);
            output.flush();
            BkBasic.linger(input, socket);
            reusable = false;
        }
        return reusable;
    }

    private boolean ready(final PushbackInputStream input,
        final Socket socket) {
        boolean ready;
        try {
            ready = this.waited(input, socket, socket.getSoTimeout());
        } catch (final IOException ex) {
            ready = false;
        }
        return ready;
    }

    private boolean waited(final PushbackInputStream input,
        final Socket socket, final int origin) throws IOException {
        try {
            socket.setSoTimeout(this.idle);
            return BkBasic.peeked(input);
        } finally {
            socket.setSoTimeout(origin);
        }
    }

    private static boolean peeked(final PushbackInputStream input)
        throws IOException {
        final int head = input.read();
        final boolean peeked = head >= 0;
        if (peeked) {
            input.unread(head);
        }
        return peeked;
    }

    private static Request live(final InputStream input, final Socket socket)
        throws IOException {
        try {
            return BkBasic.addSocketHeaders(
                new RqLive(new UnclosedInputStream(input)),
                socket
            );
        } catch (final SocketTimeoutException ex) {
            throw new HttpException(HttpURLConnection.HTTP_CLIENT_TIMEOUT, ex);
        }
    }

    private static boolean skipped(final Request req, final InputStream body,
        final InputStream input, final Socket socket) {
        boolean skipped;
        try {
            if (BkBasic.bodied(req)) {
                final byte[] buf = new byte[8192];
                int count = body.read(buf);
                while (count >= 0) {
                    count = body.read(buf);
                }
            }
            skipped = true;
        } catch (final IOException ex) {
            BkBasic.linger(input, socket);
            skipped = false;
        }
        return skipped;
    }

    private static boolean bodied(final Request req) throws IOException {
        final RqHeaders headers = new RqHeaders.Base(req);
        return headers.header("Content-Length").iterator().hasNext()
            || headers.header("Transfer-Encoding").iterator().hasNext();
    }

    private static void finish(final Request req, final InputStream body,
        final InputStream input, final Socket socket) throws IOException {
        if (BkBasic.bodied(req)) {
            BkBasic.drain(body, socket);
        }
        final byte[] buf = new byte[8192];
        int count = BkBasic.received(input, buf);
        while (count > 0) {
            count = BkBasic.received(input, buf);
        }
    }

    private static int received(final InputStream input, final byte[] buf) {
        int count;
        try {
            if (input.available() > 0) {
                count = input.read(buf);
            } else {
                count = -1;
            }
        } catch (final IOException ex) {
            count = -1;
        }
        return count;
    }

    private static void linger(final InputStream input, final Socket socket) {
        if (BkBasic.shut(socket)) {
            BkBasic.drain(input, socket);
        }
    }

    private static void drain(final InputStream stream, final Socket socket) {
        final long deadline = System.currentTimeMillis() + 2000L;
        final byte[] buf = new byte[8192];
        int count = 0;
        long remaining = deadline - System.currentTimeMillis();
        while (count >= 0 && remaining > 0L) {
            count = BkBasic.drained(stream, socket, buf, remaining);
            remaining = deadline - System.currentTimeMillis();
        }
    }

    private static boolean shut(final Socket socket) {
        boolean shut;
        try {
            socket.shutdownOutput();
            shut = true;
        } catch (final IOException | UnsupportedOperationException ex) {
            shut = false;
        }
        return shut;
    }

    private static int drained(final InputStream input, final Socket socket,
        final byte[] buf, final long remaining) {
        int count;
        try {
            socket.setSoTimeout(Math.toIntExact(remaining));
            count = input.read(buf);
        } catch (final IOException ex) {
            count = -1;
        }
        return count;
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private Response response(final Request req) {
        Response handled;
        try {
            handled = this.take.act(req);
        } catch (final HttpException ex) {
            handled = new RsFault(ex, ex.code());
        } catch (final IllegalArgumentException ex) {
            handled = new RsFault(ex, HttpURLConnection.HTTP_BAD_REQUEST);
        // @checkstyle IllegalCatchCheck (1 line)
        } catch (final Throwable ex) {
            handled = new RsFault(ex, HttpURLConnection.HTTP_INTERNAL_ERROR);
        }
        return handled;
    }

    private static Request addSocketHeaders(final Request req,
        final Socket socket) {
        return new RqWithHeader(
            new RqWithHeader(
                new RqWithHeader(
                    new RqWithHeader(
                        req,
                        BkBasic.LOCALADDR,
                        socket.getLocalAddress().getHostAddress()
                    ),
                    BkBasic.LOCALPORT,
                    String.valueOf(socket.getLocalPort())
                ),
                BkBasic.REMOTEADDR,
                socket.getInetAddress().getHostAddress()
            ),
            BkBasic.REMOTEPORT,
            String.valueOf(socket.getPort())
        );
    }
}
