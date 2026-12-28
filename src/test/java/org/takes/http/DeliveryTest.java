/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.FilterInputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.takes.Response;
import org.takes.rs.RsEmpty;
import org.takes.rs.RsText;
import org.takes.rs.RsWithBody;
import org.takes.rs.RsWithHeader;
import org.takes.rs.RsWithStatus;
import org.takes.rs.RsWithoutHeader;

/**
 * Test case for {@link Delivery}.
 *
 * @since 1.20
 */
final class DeliveryTest {

    @Test
    void tellsExactWhenBodyMatchesDeclaredLength() throws Exception {
        MatcherAssert.assertThat(
            "Body of the declared length was not found exact",
            new Delivery(
                new RsText(
                    String.format("exact ✓ %d", new SecureRandom().nextInt())
                )
            ).exact(new ByteArrayOutputStream()),
            Matchers.is(true)
        );
    }

    @Test
    void refusesBodyLongerThanDeclared() throws Exception {
        MatcherAssert.assertThat(
            "Body longer than the declared length was found exact",
            new Delivery(
                DeliveryTest.guessed(
                    String.format("guessed ✗ %d", new SecureRandom().nextInt())
                )
            ).exact(new ByteArrayOutputStream()),
            Matchers.is(false)
        );
    }

    @Test
    void keepsSurplusOffTheWire() throws Exception {
        final String body = String.format(
            "0123456789abcdef-%08x", new SecureRandom().nextInt()
        );
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        new Delivery(DeliveryTest.guessed(body)).exact(output);
        MatcherAssert.assertThat(
            "Bytes beyond the declared length were sent to the client",
            new String(output.toByteArray(), StandardCharsets.UTF_8),
            Matchers.endsWith(
                String.format(
                    "%c%c%s", (char) 13, (char) 10,
                    body.substring(0, body.length() / 2)
                )
            )
        );
    }

    @Test
    void refusesBodyShorterThanDeclared() throws Exception {
        final String body = String.format(
            "short ✂ %d", new SecureRandom().nextInt()
        );
        MatcherAssert.assertThat(
            "Body shorter than the declared length was found exact",
            new Delivery(
                new RsWithHeader(
                    new RsWithoutHeader(new RsText(body), "Content-Length"),
                    "Content-Length",
                    Integer.toString(
                        body.getBytes(StandardCharsets.UTF_8).length + 1
                    )
                )
            ).exact(new ByteArrayOutputStream()),
            Matchers.is(false)
        );
    }

    @Test
    void refusesBodyAfterNoContentHead() throws Exception {
        MatcherAssert.assertThat(
            "Body after a 204 head was found exact",
            new Delivery(
                new RsWithBody(
                    new RsWithStatus(
                        new RsEmpty(), HttpURLConnection.HTTP_NO_CONTENT
                    ),
                    new ByteArrayInputStream(
                        String.format(
                            "undeclared ☠ %d", new SecureRandom().nextInt()
                        ).getBytes(StandardCharsets.UTF_8)
                    )
                )
            ).exact(new ByteArrayOutputStream()),
            Matchers.is(false)
        );
    }

    @Test
    void printsNoBodyAfterNotModifiedHead() throws Exception {
        final String body = String.format(
            "not changed %d", new SecureRandom().nextInt()
        );
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        new Delivery(
            new RsWithStatus(
                new RsText(body), HttpURLConnection.HTTP_NOT_MODIFIED
            )
        ).exact(output);
        MatcherAssert.assertThat(
            "Body was printed after a 304 head",
            new String(output.toByteArray(), StandardCharsets.UTF_8),
            Matchers.not(Matchers.containsString(body))
        );
    }

    @Test
    void trustsBodyDeclaredChunked() throws Exception {
        MatcherAssert.assertThat(
            "Body sent under Transfer-Encoding was not trusted",
            new Delivery(
                new RsWithHeader(
                    new RsWithoutHeader(
                        new RsText("chunked ✓ body"), "Content-Length"
                    ),
                    "Transfer-Encoding", "chunked"
                )
            ).exact(new ByteArrayOutputStream()),
            Matchers.is(true)
        );
    }

    @Test
    void refusesContentLengthThatIsNoNumber() throws Exception {
        MatcherAssert.assertThat(
            "Content-Length that is not a number was found exact",
            new Delivery(
                new RsWithHeader(
                    new RsWithoutHeader(new RsText("wörd"), "Content-Length"),
                    "Content-Length", "five"
                )
            ).exact(new ByteArrayOutputStream()),
            Matchers.is(false)
        );
    }

    private static Response guessed(final String body) {
        final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        final InputStream stream = new FilterInputStream(
            new ByteArrayInputStream(bytes)
        ) {
            @Override
            public int available() {
                return bytes.length / 2;
            }
        };
        return new RsWithBody(stream);
    }
}
