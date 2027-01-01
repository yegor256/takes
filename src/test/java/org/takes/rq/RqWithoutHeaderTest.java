/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rq;

import java.io.IOException;
import java.util.Arrays;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

/**
 * Test case for {@link RqWithoutHeader}.
 *
 * @since 0.9
 */
final class RqWithoutHeaderTest {

    @Test
    void removesHttpHeaders() throws IOException {
        MatcherAssert.assertThat(
            "Request without header must not contain the removed header",
            new RqPrint(
                new RqWithoutHeader(
                    new RqWithHeader(new RqFake(), "host: example.com"),
                    "Host"
                )
            ).printHead(),
            Matchers.not(Matchers.containsString("Host: "))
        );
    }

    @Test
    void removesHeaderWithSpaceBeforeColon() throws IOException {
        MatcherAssert.assertThat(
            "Header with whitespace before the colon must be removed too",
            new RqHeaders.Base(
                new RqWithoutHeader(
                    new RqFake(
                        Arrays.asList(
                            "GET /",
                            "X-Takes-RemoteAddress : 6.6.6.6",
                            "Host: www.example.com"
                        ),
                        ""
                    ),
                    "x-takes-remoteaddress"
                )
            ).header("X-Takes-RemoteAddress"),
            Matchers.emptyIterable()
        );
    }

    @Test
    void keepsHeaderWithSameNamePrefix() throws IOException {
        MatcherAssert.assertThat(
            "A header whose name only starts with the removed one must stay",
            new RqHeaders.Base(
                new RqWithoutHeader(
                    new RqFake(
                        Arrays.asList("GET /", "Host-Extra: 1", "Host: example.com"),
                        ""
                    ),
                    "Host"
                )
            ).header("Host-Extra"),
            Matchers.contains("1")
        );
    }
}
