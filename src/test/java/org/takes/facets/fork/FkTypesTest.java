/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.facets.fork;

import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.takes.rq.RqFake;
import org.takes.rq.RqWithHeader;
import org.takes.rs.RsEmpty;
import org.takes.tk.TkEmpty;

/**
 * Test case for {@link FkTypes}.
 *
 * @since 0.9
 */
final class FkTypesTest {

    @Test
    void matchesWildcardAcceptHeader() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must match when wildcard Accept header is present",
            new FkTypes("text/xml", new RsEmpty()).route(
                new RqWithHeader(new RqFake(), "Accept", "*/* ")
            ).has(),
            Matchers.is(true)
        );
    }

    @Test
    void doesNotMatchDifferentAcceptType() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must not match when Accept header has different type",
            new FkTypes("application/json", new RsEmpty()).route(
                new RqWithHeader(new RqFake(), "Accept", "image/*")
            ).has(),
            Matchers.is(false)
        );
    }

    @Test
    void matchesAnyTypeWithWildcard() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must match any type when wildcard type is configured",
            new FkTypes("*/*", new RsEmpty()).route(
                new RqWithHeader(new RqFake(), "Accept", "text/html")
            ).has(),
            Matchers.is(true)
        );
    }

    @Test
    void matchesByCompositeType() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must match when Accept header matches one of composite types",
            new FkTypes("text/xml,text/json", new RsEmpty()).route(
                new RqWithHeader(new RqFake(), "Accept ", "text/json")
            ).has(),
            Matchers.is(true)
        );
    }

    @Test
    void ignoresWithoutHeader() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must not match when no Accept header and no wildcard",
            new FkTypes("text/plain", new RsEmpty()).route(
                new RqFake()
            ).has(),
            Matchers.is(false)
        );
    }

    @Test
    void matchesWithoutHeader() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must match when no Accept header but wildcard is included",
            new FkTypes("text/plain,*/*", new RsEmpty()).route(
                new RqFake()
            ).has(),
            Matchers.is(true)
        );
    }

    @Test
    void reliesOnTake() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must match with TkEmpty when wildcard type is present",
            new FkTypes("*/*,text/plain", new TkEmpty()).route(
                new RqFake()
            ).has(),
            Matchers.is(true)
        );
    }

    @Test
    void doesNotMatchTypeWithZeroQuality() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must not match a type rejected by the client with q=0",
            new FkTypes("application/json", new RsEmpty()).route(
                new RqWithHeader(
                    new RqFake(), "Accept", "application/json;q=0,text/plain"
                )
            ).has(),
            Matchers.is(false)
        );
    }

    @Test
    void doesNotMatchRejectedTypeThroughWildcard() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must not let a wildcard override a more specific q=0",
            new FkTypes("text/html", new RsEmpty()).route(
                new RqWithHeader(
                    new RqFake(), "Accept", "*/*;q=0.1,text/*,text/html;q=0.0"
                )
            ).has(),
            Matchers.is(false)
        );
    }

    @Test
    void matchesExactTypeWhenWildcardIsRejected() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must match an exact type when only the others are rejected",
            new FkTypes("text/html", new RsEmpty()).route(
                new RqWithHeader(
                    new RqFake(), "Accept", "text/html;q=0.5,*/*;q=0"
                )
            ).has(),
            Matchers.is(true)
        );
    }

    @Test
    void matchesTypeWithParameterOtherThanQuality() throws Exception {
        MatcherAssert.assertThat(
            "FkTypes must match a type with a parameter that is not a quality",
            new FkTypes("application/json", new RsEmpty()).route(
                new RqWithHeader(
                    new RqFake(), "Accept", "application/json;odata=verbose"
                )
            ).has(),
            Matchers.is(true)
        );
    }
}
