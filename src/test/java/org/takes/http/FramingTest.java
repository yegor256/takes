/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.security.SecureRandom;
import java.util.Arrays;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.takes.rq.RqFake;

/**
 * Test case for {@link Framing}.
 *
 * @since 1.20
 */
final class FramingTest {

    @Test
    void acceptsRequestWithoutBody() throws Exception {
        MatcherAssert.assertThat(
            "Request without a body was not accepted",
            new Framing(
                new RqFake(
                    Arrays.asList("GET /r%C3%A9sum%C3%A9 HTTP/1.1", "Host: é"),
                    ""
                )
            ).value(),
            Matchers.is(true)
        );
    }

    @Test
    void acceptsSingleContentLength() throws Exception {
        MatcherAssert.assertThat(
            "Request with a single Content-Length was not accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "POST /one HTTP/1.1",
                        String.format(
                            "Content-Length: %d",
                            new SecureRandom().nextInt(Integer.MAX_VALUE)
                        )
                    ),
                    ""
                )
            ).value(),
            Matchers.is(true)
        );
    }

    @Test
    void acceptsChunkedInAnyCase() throws Exception {
        MatcherAssert.assertThat(
            "Request with a chunked body was not accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "PUT /chunks HTTP/1.1", "transfer-encoding: ChUnKeD"
                    ),
                    ""
                )
            ).value(),
            Matchers.is(true)
        );
    }

    @Test
    void rejectsSeveralContentLengths() throws Exception {
        MatcherAssert.assertThat(
            "Request with several Content-Length headers was accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "POST /two HTTP/1.1",
                        "Content-Length: 0",
                        String.format(
                            "Content-Length: %d",
                            1 + new SecureRandom().nextInt(100)
                        )
                    ),
                    ""
                )
            ).value(),
            Matchers.is(false)
        );
    }

    @Test
    void rejectsNegativeContentLength() throws Exception {
        MatcherAssert.assertThat(
            "Request with a negative Content-Length was accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "POST /negative HTTP/1.1",
                        String.format(
                            "Content-Length: -%d",
                            1 + new SecureRandom().nextInt(100)
                        )
                    ),
                    ""
                )
            ).value(),
            Matchers.is(false)
        );
    }

    @Test
    void rejectsSignedContentLength() throws Exception {
        MatcherAssert.assertThat(
            "Request with a signed Content-Length was accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "POST /signed HTTP/1.1",
                        String.format(
                            "Content-Length: +%d",
                            new SecureRandom().nextInt(100)
                        )
                    ),
                    ""
                )
            ).value(),
            Matchers.is(false)
        );
    }

    @Test
    void rejectsContentLengthWithTransferEncoding() throws Exception {
        MatcherAssert.assertThat(
            "Request with both Content-Length and Transfer-Encoding was accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "POST /both HTTP/1.1",
                        "Content-Length: 7",
                        "Transfer-Encoding: chunked"
                    ),
                    ""
                )
            ).value(),
            Matchers.is(false)
        );
    }

    @Test
    void rejectsTransferEncodingOtherThanChunked() throws Exception {
        MatcherAssert.assertThat(
            "Request with a transfer coding that is not decoded was accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "POST /gzip HTTP/1.1",
                        "Transfer-Encoding: gzip, chunked"
                    ),
                    ""
                )
            ).value(),
            Matchers.is(false)
        );
    }

    @Test
    void rejectsSeveralTransferEncodings() throws Exception {
        MatcherAssert.assertThat(
            "Request with several Transfer-Encoding headers was accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "POST /twice HTTP/1.1",
                        "Transfer-Encoding: chunked",
                        "Transfer-Encoding: chunked"
                    ),
                    ""
                )
            ).value(),
            Matchers.is(false)
        );
    }

    @Test
    void rejectsChunkedBodyOfLegacyRequest() throws Exception {
        MatcherAssert.assertThat(
            "Chunked body of an HTTP/1.0 request was accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        String.format(
                            "POST /old/%d HTTP/1.0",
                            new SecureRandom().nextInt(10_000)
                        ),
                        "Connection: keep-alive",
                        "Transfer-Encoding: chunked"
                    ),
                    ""
                )
            ).value(),
            Matchers.is(false)
        );
    }

    @Test
    void rejectsRequestExpectingContinue() throws Exception {
        MatcherAssert.assertThat(
            "Request expecting 100 Continue was accepted",
            new Framing(
                new RqFake(
                    Arrays.asList(
                        "PUT /upload/52 HTTP/1.1",
                        String.format(
                            "Content-Length: %d",
                            new SecureRandom().nextInt(Integer.MAX_VALUE)
                        ),
                        "expect: 100-Continue"
                    ),
                    ""
                )
            ).value(),
            Matchers.is(false)
        );
    }
}
