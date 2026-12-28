/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rq;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * Test case for {@link CapInputStream}.
 *
 * @since 0.16
 */
@SuppressWarnings("PMD.UnnecessaryLocalRule")
final class CapInputStreamTest {

    @Test
    void putsCapOnStream() throws IOException {
        final InputStream stream = new ByteArrayInputStream(new byte[1000]);
        final CapInputStream wrapper = new CapInputStream(stream, 5L);
        MatcherAssert.assertThat(
            "Available bytes must not exceed the capacity limit",
            wrapper.available(),
            Matchers.equalTo(5)
        );
    }

    @Test
    void availableDoesNotExceedOrigin() throws IOException {
        final InputStream stream = new ByteArrayInputStream(new byte[4]);
        final CapInputStream wrapper = new CapInputStream(stream, 50L);
        MatcherAssert.assertThat(
            "Available bytes must not exceed the origin availability",
            wrapper.available(),
            Matchers.equalTo(4)
        );
    }

    @Test
    void closesStream() throws Exception {
        final InputStream stream = Mockito.mock(InputStream.class);
        try (CapInputStream wrapper = new CapInputStream(stream, 0L)) {
            wrapper.available();
        }
        Mockito.verify(stream, Mockito.times(1)).close();
    }

    @Test
    void skipsOnStream() throws Exception {
        final long skip = 25L;
        final InputStream stream = Mockito.mock(InputStream.class);
        try (CapInputStream wrapper = new CapInputStream(stream, 50L)) {
            wrapper.skip(skip);
        }
        Mockito.verify(stream, Mockito.times(1)).skip(skip);
    }

    @Test
    void skipRespectsCap() throws IOException {
        final InputStream stream = new ByteArrayInputStream(new byte[100]);
        final CapInputStream wrapper = new CapInputStream(stream, 50L);
        final long skipped = wrapper.skip(75L);
        MatcherAssert.assertThat(
            "Skip operation must respect the stream capacity limit",
            skipped,
            Matchers.equalTo(50L)
        );
    }

    @Test
    void readsWhenCapIsLargerThanMaxInteger() throws IOException {
        MatcherAssert.assertThat(
            "Read must fill the buffer when the cap does not fit into an integer",
            new CapInputStream(
                new ByteArrayInputStream(new byte[100]), 3_000_000_000L
            ).read(new byte[10]),
            Matchers.equalTo(10)
        );
    }

    @Test
    void readsWhenCapIsMultipleOfIntegerRange() throws IOException {
        MatcherAssert.assertThat(
            "Read must make progress when the lower half of the cap is zero",
            new CapInputStream(
                new ByteArrayInputStream(new byte[100]), 4_294_967_296L
            ).read(new byte[10]),
            Matchers.equalTo(10)
        );
    }
}
