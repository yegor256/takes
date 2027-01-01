/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rq.form;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.hamcrest.core.IsSame;
import org.junit.jupiter.api.Test;
import org.takes.rq.RqBuffered;
import org.takes.rq.RqFake;
import org.takes.rq.RqForm;

/**
 * Test case for {@link RqFormBase}.
 *
 * @since 0.33
 */
final class RqFormBaseTest {

    @Test
    void parsesHttpBodyParam() throws IOException {
        MatcherAssert.assertThat(
            "Form parameter beta must be URL-decoded properly",
            RqFormBaseTest.formRequest().param("beta"),
            Matchers.hasItem(" Yes ")
        );
    }

    @Test
    void parsesHttpBodyNames() throws IOException {
        MatcherAssert.assertThat(
            "Form parameter names must contain alpha",
            RqFormBaseTest.formRequest().names(),
            Matchers.hasItem("alpha")
        );
    }

    @Test
    void findsParamByPercentEncodedUppercaseName() throws IOException {
        MatcherAssert.assertThat(
            "Percent-encoded uppercase letter in name must be lowered as well",
            new RqFormBase(
                new RqFake("POST", "/ HTTP/1.1", "%4Eame=Alice")
            ).param("Name"),
            Matchers.contains("Alice")
        );
    }

    @Test
    void mergesParamsWithEquivalentNames() throws IOException {
        MatcherAssert.assertThat(
            "Literal and percent-encoded forms of a name must be the same param",
            new RqFormBase(
                new RqFake(
                    "POST", "/ HTTP/1.1", "Name=Alice&%4Eame=Bob&%6eame=Carol"
                )
            ).param("name"),
            Matchers.contains("Alice", "Bob", "Carol")
        );
    }

    @Test
    void sameInstance() throws IOException {
        final RqForm req = new RqFormBase(
            new RqBuffered(
                new RqFake(
                    Arrays.asList(
                        "GET /path?a=3",
                        "Host: www.example2.com"
                    ),
                    "alpha=a+b+c&beta=%20No%20"
                )
            )
        );
        MatcherAssert.assertThat(
            "Form names method must return same instance on multiple calls",
            req.names(),
            new IsSame<>(req.names())
        );
    }

    private static RqForm formRequest() throws IOException {
        final String body = "alpha=a+b+c&beta=%20Yes%20";
        return new RqFormBase(
            new RqBuffered(
                new RqFake(
                    Arrays.asList(
                        "GET /h?a=3",
                        "Host: www.example.com",
                        String.format(
                            "Content-Length: %d",
                            body.getBytes(StandardCharsets.UTF_8).length
                        )
                    ),
                    body
                )
            )
        );
    }
}
