/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test case for {@link Farewell}.
 *
 * @since 1.20
 */
final class FarewellTest {

    @Test
    void readsBodyToItsEnd() throws Exception {
        final InputStream body = new ByteArrayInputStream(
            String.format(
                "nobody reads this ✉ %d", new SecureRandom().nextInt()
            ).getBytes(StandardCharsets.UTF_8)
        );
        try (
            MkSocket socket = new MkSocket(
                new ByteArrayInputStream(new byte[0])
            )
        ) {
            new Farewell(socket.getInputStream(), socket, 300L).drain(body);
        }
        MatcherAssert.assertThat(
            "Unread request body was left behind when closing",
            body.available(),
            Matchers.is(0)
        );
    }

    @Test
    void discardsBytesAlreadyReceived() throws Exception {
        final InputStream input = new ByteArrayInputStream(
            String.format(
                "leftover ¤ nobody asked for %d", new SecureRandom().nextInt()
            ).getBytes(StandardCharsets.UTF_8)
        );
        try (MkSocket socket = new MkSocket(input)) {
            new Farewell(input, socket, 300L).discard();
        }
        MatcherAssert.assertThat(
            "Bytes already received were left behind when closing",
            input.available(),
            Matchers.is(0)
        );
    }

    @Test
    void stopsDiscardingWhenClientNeverStopsSending() throws Exception {
        final SecureRandom random = new SecureRandom();
        final InputStream input = new InputStream() {
            @Override
            public int read() {
                return random.nextInt(256);
            }

            @Override
            public int read(final byte[] buf, final int off, final int len) {
                random.nextBytes(buf);
                return len;
            }

            @Override
            public int available() {
                return 1 + random.nextInt(8192);
            }
        };
        try (MkSocket socket = new MkSocket(input)) {
            Assertions.assertTimeoutPreemptively(
                Duration.ofSeconds(3L),
                () -> new Farewell(
                    input, socket, 100L + random.nextInt(200)
                ).discard(),
                "Discarding outlived its budget while the client kept sending"
            );
        }
    }
}
