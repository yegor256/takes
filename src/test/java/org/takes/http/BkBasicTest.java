/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import com.jcabi.http.request.JdkRequest;
import com.jcabi.http.response.RestResponse;
import com.jcabi.matchers.RegexMatchers;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.cactoos.bytes.BytesOf;
import org.cactoos.text.Joined;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.takes.Request;
import org.takes.facets.fork.FkRegex;
import org.takes.facets.fork.TkFork;
import org.takes.rq.RqFake;
import org.takes.rq.RqHeaders;
import org.takes.rq.RqPrint;
import org.takes.rq.RqSocket;
import org.takes.rs.ResponseOf;
import org.takes.rs.RsText;
import org.takes.rs.RsWithStatus;
import org.takes.tk.TkText;

/**
 * Test case for {@link BkBasic}.
 *
 * @since 0.15.2
 */
@SuppressWarnings("PMD.UnnecessaryLocalRule")
final class BkBasicTest {

    /**
     * Carriage return constant.
     */
    private static final String CRLF =
        String.valueOf((char) 13) + (char) 10;

    /**
     * POST header constant.
     */
    private static final String POST = "POST / HTTP/1.1";

    /**
     * Host header constant.
     */
    private static final String HOST = "Host:localhost";

    @Test
    void handlesSocket() throws Exception {
        final MkSocket socket = BkBasicTest.createMockSocket();
        final ByteArrayOutputStream baos = socket.bufferedOutput();
        final String hello = "Hello World";
        new BkBasic(new TkText(hello)).accept(socket);
        MatcherAssert.assertThat(
            "Socket output must contain the response text",
            baos.toString(StandardCharsets.UTF_8),
            Matchers.containsString(hello)
        );
    }

    @Test
    @Tag("deep")
    void returnsProperResponseCodeOnInvalidUrl() throws Exception {
        final AtomicReference<Integer> status = new AtomicReference<>();
        new FtRemote(
            new TkFork(
                new FkRegex("/path/a", new TkText("a")),
                new FkRegex("/path/b", new TkText("b"))
            )
        ).exec(
            home -> status.set(
                new JdkRequest(String.format("%s/path/c", home))
                    .fetch()
                    .as(RestResponse.class)
                    .status()
            )
        );
        MatcherAssert.assertThat(
            "Request to unregistered path must return HTTP 404 Not Found",
            status.get(),
            Matchers.equalTo(HttpURLConnection.HTTP_NOT_FOUND)
        );
    }

    @Test
    void localAddressHeaderHasNoSlashes() throws Exception {
        final RqHeaders.Smart smart = new RqHeaders.Smart(
            BkBasicTest.capturedRequest()
        );
        MatcherAssert.assertThat(
            "X-Takes-LocalAddress header must not contain slashes",
            smart.single("X-Takes-LocalAddress", ""),
            Matchers.not(Matchers.containsString("/"))
        );
    }

    @Test
    void remoteAddressHeaderHasNoSlashes() throws Exception {
        final RqHeaders.Smart smart = new RqHeaders.Smart(
            BkBasicTest.capturedRequest()
        );
        MatcherAssert.assertThat(
            "X-Takes-RemoteAddress header must not contain slashes",
            smart.single("X-Takes-RemoteAddress", ""),
            Matchers.not(Matchers.containsString("/"))
        );
    }

    @Test
    void localSocketAddressIsPresent() throws Exception {
        MatcherAssert.assertThat(
            "Local socket address must be present",
            new RqSocket(BkBasicTest.capturedRequest()).getLocalAddress(),
            Matchers.notNullValue()
        );
    }

    @Test
    void localSocketPortIsZeroForMock() throws Exception {
        MatcherAssert.assertThat(
            "Local socket port must be zero for mock socket",
            new RqSocket(BkBasicTest.capturedRequest()).getLocalPort(),
            Matchers.equalTo(0)
        );
    }

    @Test
    void remoteSocketAddressIsPresent() throws Exception {
        MatcherAssert.assertThat(
            "Remote socket address must be present",
            new RqSocket(BkBasicTest.capturedRequest()).getRemoteAddress(),
            Matchers.notNullValue()
        );
    }

    @Test
    void remoteSocketPortIsZeroForMock() throws Exception {
        MatcherAssert.assertThat(
            "Remote socket port must be zero for mock socket",
            new RqSocket(BkBasicTest.capturedRequest()).getRemotePort(),
            Matchers.equalTo(0)
        );
    }

    @Test
    @SuppressWarnings("PMD.CloseResource")
    void handlesTwoRequestInOneConnection() throws Exception {
        final String text = "Hello Twice!";
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ServerSocket server = new ServerSocket(0)) {
            new Thread(
                () -> {
                    try {
                        new BkBasic(new TkText(text)).accept(
                            server.accept()
                        );
                    } catch (final IOException exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            ).start();
            try (
                Socket socket = new Socket(
                    InetAddress.getLoopbackAddress(),
                    server.getLocalPort()
                )
            ) {
                socket.getOutputStream().write(
                    new Joined(
                        BkBasicTest.CRLF,
                        BkBasicTest.POST,
                        BkBasicTest.HOST,
                        "Content-Length: 11",
                        "",
                        "Hello First",
                        BkBasicTest.POST,
                        BkBasicTest.HOST,
                        "Content-Length: 12",
                        "",
                        "Hello Second"
                    ).asString().getBytes(StandardCharsets.UTF_8)
                );
                final InputStream input = socket.getInputStream();
                final byte[] buffer = new byte[4096];
                for (
                    int count = input.read(buffer);
                    count != -1;
                    count = input.read(buffer)
                ) {
                    output.write(buffer, 0, count);
                }
            }
        }
        MatcherAssert.assertThat(
            "Two responses must be sent in one connection",
            output.toString(StandardCharsets.UTF_8),
            RegexMatchers.containsPattern(
                String.format("(?s)%s.*?%s", text, text)
            )
        );
    }

    @Test
    void endsChunkedBodyWhileConnectionStaysOpen() throws Exception {
        final String text = "Hello Chunked!";
        final StringBuilder body = new StringBuilder();
        try (ServerSocket server = new ServerSocket(0)) {
            final Thread thread = new Thread(
                () -> {
                    try {
                        new BkBasic(
                            req -> {
                                body.append(
                                    new String(
                                        req.body().readAllBytes(),
                                        StandardCharsets.UTF_8
                                    )
                                );
                                return new RsText("done");
                            }
                        ).accept(server.accept());
                    } catch (final IOException exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            );
            thread.start();
            try (
                Socket socket = new Socket(
                    InetAddress.getLoopbackAddress(),
                    server.getLocalPort()
                )
            ) {
                socket.setSoTimeout(3000);
                socket.getOutputStream().write(
                    new Joined(
                        BkBasicTest.CRLF,
                        BkBasicTest.POST,
                        BkBasicTest.HOST,
                        "Transfer-Encoding: chunked",
                        "",
                        "e",
                        text,
                        "0",
                        ""
                    ).asString().getBytes(StandardCharsets.UTF_8)
                );
                socket.getInputStream().readAllBytes();
            }
            thread.join(3000);
        }
        MatcherAssert.assertThat(
            "Chunked body must end without waiting for the socket to close",
            body.toString(),
            Matchers.equalTo(text)
        );
    }

    @Test
    void sendsResponseBeforeUnreadBodyArrives() throws Exception {
        final String text = "Too large!";
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ServerSocket server = new ServerSocket(0)) {
            new Thread(
                () -> {
                    try {
                        new BkBasic(
                            req -> new RsWithStatus(
                                new RsText(text),
                                HttpURLConnection.HTTP_ENTITY_TOO_LARGE
                            )
                        ).accept(server.accept());
                    } catch (final IOException exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            ).start();
            try (
                Socket socket = new Socket(
                    InetAddress.getLoopbackAddress(),
                    server.getLocalPort()
                );
                InputStream input = socket.getInputStream()
            ) {
                socket.setSoTimeout(3000);
                socket.getOutputStream().write(
                    new Joined(
                        BkBasicTest.CRLF,
                        BkBasicTest.POST,
                        BkBasicTest.HOST,
                        "Content-Length: 10000000",
                        "",
                        "start"
                    ).asString().getBytes(StandardCharsets.UTF_8)
                );
                final byte[] buffer = new byte[4096];
                for (
                    int count = input.read(buffer);
                    count != -1;
                    count = input.read(buffer)
                ) {
                    output.write(buffer, 0, count);
                    if (output.toString(StandardCharsets.UTF_8).endsWith(text)) {
                        break;
                    }
                }
            }
        }
        MatcherAssert.assertThat(
            "Response must arrive before the declared body is sent",
            output.toString(StandardCharsets.UTF_8),
            Matchers.endsWith(text)
        );
    }

    @Test
    void closesConnectionWhenUnreadBodyIsTooLarge() throws Exception {
        final AtomicInteger calls = new AtomicInteger();
        try (
            MkSocket socket = new MkSocket(
                new ByteArrayInputStream(
                    new BytesOf(
                        new Joined(
                            BkBasicTest.CRLF,
                            BkBasicTest.POST,
                            BkBasicTest.HOST,
                            "Content-Length: 100000",
                            "",
                            "x".repeat(100_000).concat("GET / HTTP/1.1"),
                            BkBasicTest.HOST,
                            "",
                            ""
                        )
                    ).asBytes()
                )
            )
        ) {
            new BkBasic(
                req -> {
                    calls.incrementAndGet();
                    return new RsText("refused");
                }
            ).accept(socket);
        }
        MatcherAssert.assertThat(
            "Connection must not be reused after a large unread body",
            calls.get(),
            Matchers.equalTo(1)
        );
    }

    /**
     * BkBasic can return HTTP status 411 when a persistent connection request
     * has no Content-Length.
     *
     * @throws Exception If some problem inside
     */
    @Disabled
    @Test
    @SuppressWarnings("PMD.CloseResource")
    void returnsProperResponseCodeOnNoContentLength() throws Exception {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final String text = "Say hello!";
        try (ServerSocket server = new ServerSocket(0)) {
            new Thread(
                () -> {
                    try {
                        new BkBasic(new TkText("411 Test")).accept(
                            server.accept()
                        );
                    } catch (final IOException exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            ).start();
            try (
                Socket socket = new Socket(
                    server.getInetAddress(),
                    server.getLocalPort()
                )
            ) {
                socket.getOutputStream().write(
                    new BytesOf(
                        new Joined(
                            BkBasicTest.CRLF,
                            BkBasicTest.POST,
                            BkBasicTest.HOST,
                            "",
                            text
                        )
                    ).asBytes()
                );
                final InputStream input = socket.getInputStream();
                final byte[] buffer = new byte[4096];
                for (
                    int count = input.read(buffer);
                    count != -1;
                    count = input.read(buffer)
                ) {
                    output.write(buffer, 0, count);
                }
            }
        }
        MatcherAssert.assertThat(
            "Response must contain 411 status for missing Content-Length",
            output.toString(StandardCharsets.UTF_8),
            Matchers.containsString("HTTP/1.1 411 Length Required")
        );
    }

    /**
     * BkBasic can accept no content-length on closed connection.
     *
     * @throws Exception If some problem inside
     */
    @Disabled
    @Test
    @SuppressWarnings("PMD.CloseResource")
    void acceptsNoContentLengthOnClosedConnection() throws Exception {
        final String text = "Close Test";
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final String greetings = "Hi everyone";
        try (ServerSocket server = new ServerSocket(0)) {
            new Thread(
                () -> {
                    try {
                        new BkBasic(new TkText(text)).accept(
                            server.accept()
                        );
                    } catch (final IOException exception) {
                        throw new IllegalStateException(exception);
                    }
                }
            ).start();
            try (
                Socket socket = new Socket(
                    server.getInetAddress(),
                    server.getLocalPort()
                )
            ) {
                socket.getOutputStream().write(
                    new BytesOf(
                        new Joined(
                            BkBasicTest.CRLF,
                            BkBasicTest.POST,
                            BkBasicTest.HOST,
                            "Connection: Close",
                            "",
                            greetings
                        )
                    ).asBytes()
                );
                final InputStream input = socket.getInputStream();
                final byte[] buffer = new byte[4096];
                for (
                    int count = input.read(buffer);
                    count != -2;
                    count = input.read(buffer)
                ) {
                    output.write(buffer, 0, count);
                }
            }
        }
        MatcherAssert.assertThat(
            "Response must contain text for closed connection request",
            output.toString(StandardCharsets.UTF_8),
            Matchers.containsString(text)
        );
    }

    /**
     * BkBasic can return HTTP status 400 (Bad Request) when a request has an
     * invalid URI.
     */
    @Test
    void returnsABadRequestToAMissingPath() throws Exception {
        MatcherAssert.assertThat(
            "Must return bad request to an invalid request URI",
            this.responseForPath("GET", "\\"),
            Matchers.containsString("400 Bad Request")
        );
    }

    /**
     * BkBasic can return HTTP status 400 (Bad Request) when a request has an
     * unencodable URI.
     *
     * @throws Exception If some problem inside
     */
    @Test
    void returnsABadRequestToAControlCharInPath() throws Exception {
        MatcherAssert.assertThat(
            "Must return bad request to an invalid request URI",
            this.responseForPath("GET", String.format("/%c", (char) 10)),
            Matchers.containsString("400 Bad Request")
        );
    }

    private static MkSocket createMockSocket() throws Exception {
        return new MkSocket(
            new ByteArrayInputStream(
                new BytesOf(
                    new Joined(
                        BkBasicTest.CRLF,
                        "GET / HTTP/1.1",
                        BkBasicTest.HOST,
                        "Content-Length: 2",
                        "",
                        "hi"
                    )
                ).asBytes()
            )
        );
    }

    private static Request capturedRequest() throws Exception {
        try (Socket socket = BkBasicTest.createMockSocket()) {
            final AtomicReference<Request> ref = new AtomicReference<>();
            new BkBasic(
                req -> {
                    ref.set(req);
                    return new ResponseOf(
                        () -> Collections.singletonList("HTTP/1.1 200 OK"),
                        req::body
                    );
                }
            ).accept(socket);
            return ref.get();
        }
    }

    private String responseForPath(final String method, final String path)
        throws Exception {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ServerSocket server = new ServerSocket(0)) {
            new Thread(
                () -> {
                    try {
                        new BkBasic(
                            new TkFork(
                                new FkRegex("/", new TkText("hello"))
                            )
                        ).accept(server.accept());
                    } catch (final IOException ex) {
                        throw new IllegalStateException(ex);
                    }
                }
            ).start();
            try (
                Socket socket = new Socket(server.getInetAddress(), server.getLocalPort());
                OutputStream socketOutBuffer = socket.getOutputStream();
                InputStream sockerInStream = socket.getInputStream()
            ) {
                socketOutBuffer.write(
                    new RqPrint(new RqFake(method, path))
                        .asString().getBytes(StandardCharsets.UTF_8)
                );
                final byte[] buffer = new byte[4096];
                for (
                    int count = sockerInStream.read(buffer); count != -1;
                    count = sockerInStream.read(buffer)
                ) {
                    output.write(buffer, 0, count);
                }
            }
        }
        return output.toString(StandardCharsets.UTF_8);
    }
}
