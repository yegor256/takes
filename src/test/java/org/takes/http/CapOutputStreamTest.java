/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.ByteArrayOutputStream;
import java.security.SecureRandom;
import java.util.Arrays;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;

/**
 * Test case for {@link CapOutputStream}.
 *
 * @since 1.20
 */
final class CapOutputStreamTest {

    @Test
    void forwardsOnlyBytesWithinCap() throws Exception {
        final SecureRandom random = new SecureRandom();
        final byte[] data = new byte[64 + random.nextInt(64)];
        random.nextBytes(data);
        final int cap = 1 + random.nextInt(32);
        final ByteArrayOutputStream origin = new ByteArrayOutputStream();
        try (CapOutputStream stream = new CapOutputStream(origin, cap)) {
            stream.write(data[0]);
            stream.write(data, 1, data.length - 1);
        }
        MatcherAssert.assertThat(
            "Bytes beyond the cap were not dropped",
            origin.toByteArray(),
            Matchers.equalTo(Arrays.copyOf(data, cap))
        );
    }

    @Test
    void tellsExactWhenOfferedAsManyBytesAsCap() throws Exception {
        final SecureRandom random = new SecureRandom();
        final byte[] data = new byte[2 + random.nextInt(64)];
        random.nextBytes(data);
        try (
            CapOutputStream stream = new CapOutputStream(
                new ByteArrayOutputStream(), data.length
            )
        ) {
            stream.write(data[0]);
            stream.write(data, 1, data.length - 1);
            MatcherAssert.assertThat(
                "Stream offered as many bytes as its cap was not exact",
                stream.exact(),
                Matchers.is(true)
            );
        }
    }

    @Test
    void tellsInexactWhenOfferedMore() throws Exception {
        final SecureRandom random = new SecureRandom();
        final byte[] data = new byte[2 + random.nextInt(64)];
        random.nextBytes(data);
        try (
            CapOutputStream stream = new CapOutputStream(
                new ByteArrayOutputStream(), data.length - 1
            )
        ) {
            stream.write(data);
            MatcherAssert.assertThat(
                "Stream offered more bytes than its cap was exact",
                stream.exact(),
                Matchers.is(false)
            );
        }
    }

    @Test
    void tellsInexactWhenOfferedLess() throws Exception {
        final SecureRandom random = new SecureRandom();
        final byte[] data = new byte[1 + random.nextInt(64)];
        random.nextBytes(data);
        try (
            CapOutputStream stream = new CapOutputStream(
                new ByteArrayOutputStream(), data.length + 1L
            )
        ) {
            stream.write(data);
            MatcherAssert.assertThat(
                "Stream offered fewer bytes than its cap was exact",
                stream.exact(),
                Matchers.is(false)
            );
        }
    }
}
