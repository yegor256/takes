/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rq;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import org.apache.commons.io.IOUtils;
import org.cactoos.text.Joined;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

/**
 * Test case for {@link ChunkedInputStream}.
 *
 * @since 0.31.2
 */
@SuppressWarnings("PMD.UnnecessaryLocalRule")
final class ChunkedInputStreamTest {

    @Test
    void readsOneChunkContent() throws IOException {
        final String data = "1234567890abcdef";
        try (InputStream stream = ChunkedInputStreamTest.stream(data)) {
            final byte[] buf = new byte[data.length()];
            stream.read(buf);
            MatcherAssert.assertThat(
                "Buffer content must match the expected data bytes",
                buf,
                Matchers.equalTo(data.getBytes(StandardCharsets.UTF_8))
            );
        }
    }

    @Test
    void readsOneChunkByteCount() throws IOException {
        final String data = "1234567890abcdef";
        try (InputStream stream = ChunkedInputStreamTest.stream(data)) {
            MatcherAssert.assertThat(
                "Number of bytes read must equal the data length",
                stream.read(new byte[data.length()]),
                Matchers.equalTo(data.length())
            );
        }
    }

    @Test
    void exhaustsStreamAfterReadingOneChunk() throws IOException {
        final String data = "1234567890abcdef";
        try (InputStream stream = ChunkedInputStreamTest.stream(data)) {
            stream.read(new byte[data.length()]);
            MatcherAssert.assertThat(
                "Stream must have no bytes available after reading all data",
                stream.available(),
                Matchers.equalTo(0)
            );
        }
    }

    @Test
    void readsManyChunksContent() throws IOException {
        final String first = "Takes is";
        final String second = "a true object-";
        final String third = "oriented framework";
        final String data = first + second + third;
        try (InputStream stream = ChunkedInputStreamTest.multiStream(first, second, third)) {
            final byte[] buf = new byte[data.length()];
            stream.read(buf);
            MatcherAssert.assertThat(
                "Buffer content must match the expected data bytes",
                buf,
                Matchers.equalTo(data.getBytes(StandardCharsets.UTF_8))
            );
        }
    }

    @Test
    void readsManyChunksByteCount() throws IOException {
        final String first = "Takes is";
        final String second = "a true object-";
        final String third = "oriented framework";
        final int length = (first + second + third).length();
        try (InputStream stream = ChunkedInputStreamTest.multiStream(first, second, third)) {
            MatcherAssert.assertThat(
                "Number of bytes read must equal the total length of all chunks",
                stream.read(new byte[length]),
                Matchers.equalTo(length)
            );
        }
    }

    @Test
    void exhaustsStreamAfterReadingManyChunks() throws IOException {
        final String first = "Takes is";
        final String second = "a true object-";
        final String third = "oriented framework";
        final int length = (first + second + third).length();
        try (InputStream stream = ChunkedInputStreamTest.multiStream(first, second, third)) {
            stream.read(new byte[length]);
            MatcherAssert.assertThat(
                "Stream must have no bytes available after reading all data",
                stream.available(),
                Matchers.equalTo(0)
            );
        }
    }

    @Test
    void ignoresParameterAfterSemiColon() throws IOException {
        final String data = "Build and Run";
        final String ignored = ";ignored-stuff";
        final String length = Integer.toHexString(data.length());
        try (
            InputStream stream = new ChunkedInputStream(
                IOUtils.toInputStream(
                    new Joined(
                        String.valueOf((char) 13) + (char) 10,
                        length + ignored,
                        data,
                        "0",
                        ""
                    ).toString(),
                    StandardCharsets.UTF_8
                )
            )
        ) {
            final byte[] buf = new byte[data.length()];
            stream.read(buf);
            MatcherAssert.assertThat(
                "Buffer content must match the expected data bytes",
                buf,
                Matchers.equalTo(data.getBytes(StandardCharsets.UTF_8))
            );
        }
    }

    @Test
    void readsCorrectByteCountWithOversizedBuffer() throws IOException {
        final String data = "Hello, World!";
        try (InputStream stream = ChunkedInputStreamTest.stream(data)) {
            MatcherAssert.assertThat(
                "Number of bytes read must equal the data length",
                stream.read(new byte[data.length() + 10]),
                Matchers.equalTo(data.length())
            );
        }
    }

    @Test
    void fillsBufferCorrectlyWithOversizedBuffer() throws IOException {
        final String data = "Hello, World!";
        try (InputStream stream = ChunkedInputStreamTest.stream(data)) {
            final byte[] buf = new byte[data.length() + 10];
            stream.read(buf);
            MatcherAssert.assertThat(
                "Buffer must contain data followed by zero-filled padding",
                buf,
                Matchers.equalTo(
                    (data + new String(new byte[10], StandardCharsets.UTF_8))
                        .getBytes(StandardCharsets.UTF_8)
                )
            );
        }
    }

    @Test
    void consumesTrailerSectionAfterLastChunk() throws IOException {
        final String next = "next ⏭ message";
        final InputStream origin = IOUtils.toInputStream(
            new Joined(
                String.valueOf((char) 13) + (char) 10,
                "5", "hello", "0", "X-Checksum: 9f3c", "", next
            ).toString(),
            StandardCharsets.UTF_8
        );
        try (InputStream stream = new ChunkedInputStream(origin)) {
            stream.read(new byte[16]);
        }
        MatcherAssert.assertThat(
            "Trailer section was left in the stream after the last chunk",
            IOUtils.toString(origin, StandardCharsets.UTF_8),
            Matchers.equalTo(next)
        );
    }

    @Test
    void rejectsTrailerBeyondLimit() throws IOException {
        try (InputStream stream = ChunkedInputStreamTest.oversized()) {
            MatcherAssert.assertThat(
                "Trailer section beyond the limit was not rejected",
                Assertions.assertThrows(
                    IOException.class, stream::read
                ).getMessage(),
                Matchers.containsString("Trailer")
            );
        }
    }

    @Test
    void rejectsEveryReadAfterTrailerBeyondLimit() throws IOException {
        int failures = 0;
        try (InputStream stream = ChunkedInputStreamTest.oversized()) {
            for (int attempt = 0; attempt < 3; ++attempt) {
                try {
                    stream.read(new byte[16]);
                } catch (final IOException ex) {
                    ++failures;
                }
            }
        }
        MatcherAssert.assertThat(
            "Stream went on after rejecting its trailer section",
            failures,
            Matchers.is(3)
        );
    }

    @Test
    void rejectsTrailerLineEndedByBareLineFeed() throws IOException {
        try (
            InputStream stream = ChunkedInputStreamTest.raw(
                String.format(
                    "0%c%cX-Sum: 9f3c ✓%c%cGET /smuggled HTTP/1.1%c%c",
                    (char) 13, (char) 10, (char) 10, (char) 10,
                    (char) 13, (char) 10
                )
            )
        ) {
            MatcherAssert.assertThat(
                "Trailer line ended by a bare LF was not rejected",
                Assertions.assertThrows(
                    IOException.class, () -> stream.read(new byte[16])
                ).getMessage(),
                Matchers.containsString("CRLF")
            );
        }
    }

    @Test
    void rejectsTrailerLineEndedByRepeatedCarriageReturn() throws IOException {
        try (
            InputStream stream = ChunkedInputStreamTest.raw(
                String.format(
                    "0%c%c%c%c%c%cGET /smuggled HTTP/1.1%c%c",
                    (char) 13, (char) 10, (char) 13, (char) 13, (char) 13,
                    (char) 10, (char) 13, (char) 10
                )
            )
        ) {
            MatcherAssert.assertThat(
                "Trailer line ended by a bare CR was not rejected",
                Assertions.assertThrows(
                    IOException.class, () -> stream.read(new byte[16])
                ).getMessage(),
                Matchers.containsString("CRLF")
            );
        }
    }

    @Test
    void rejectsEveryReadAfterBareLineFeedInTrailer() throws IOException {
        int failures = 0;
        try (
            InputStream stream = ChunkedInputStreamTest.raw(
                String.format(
                    "0%c%cX-A: 1%cX-B: 2%c%c%c%c",
                    (char) 13, (char) 10, (char) 10, (char) 13, (char) 10,
                    (char) 13, (char) 10
                )
            )
        ) {
            for (int attempt = 0; attempt < 3; ++attempt) {
                try {
                    stream.read(new byte[16]);
                } catch (final IOException ex) {
                    ++failures;
                }
            }
        }
        MatcherAssert.assertThat(
            "Stream went on after rejecting a line end in its trailer",
            failures,
            Matchers.is(3)
        );
    }

    @Test
    void rejectsNegativeChunkSize() throws IOException {
        try (
            InputStream stream = ChunkedInputStreamTest.lines(
                "-1", "smuggled ☠ body", "0", "", ""
            )
        ) {
            MatcherAssert.assertThat(
                "Negative chunk size was not rejected",
                Assertions.assertThrows(
                    IOException.class, () -> stream.read(new byte[32])
                ).getMessage(),
                Matchers.containsString("Bad chunk size")
            );
        }
    }

    @Test
    void rejectsSignedChunkSize() throws IOException {
        try (
            InputStream stream = ChunkedInputStreamTest.lines(
                "+5", "hello", "0", "", ""
            )
        ) {
            MatcherAssert.assertThat(
                "Chunk size with a sign was not rejected",
                Assertions.assertThrows(
                    IOException.class, () -> stream.read(new byte[32])
                ).getMessage(),
                Matchers.containsString("Bad chunk size")
            );
        }
    }

    @Test
    void rejectsChunkSizeAfterWhitespace() throws IOException {
        try (
            InputStream stream = ChunkedInputStreamTest.lines(
                " 5", "hello", "0", "", ""
            )
        ) {
            MatcherAssert.assertThat(
                "Chunk size after whitespace was not rejected",
                Assertions.assertThrows(
                    IOException.class, () -> stream.read(new byte[32])
                ).getMessage(),
                Matchers.containsString("Bad chunk size")
            );
        }
    }

    private static InputStream lines(final String... lines) {
        return ChunkedInputStreamTest.raw(
            new Joined(
                String.valueOf((char) 13) + (char) 10, lines
            ).toString()
        );
    }

    private static InputStream raw(final String data) {
        return new ChunkedInputStream(
            IOUtils.toInputStream(data, StandardCharsets.UTF_8)
        );
    }

    private static InputStream oversized() {
        final SecureRandom random = new SecureRandom();
        final Collection<String> lines = new ArrayList<>(800);
        lines.add("0");
        final int total = 600 + random.nextInt(100);
        for (int line = 0; line < total; ++line) {
            lines.add(
                String.format("X-Trailer-%d: %08x é", line, random.nextInt())
            );
        }
        lines.add("");
        lines.add("GET /smuggled HTTP/1.1");
        return new ChunkedInputStream(
            IOUtils.toInputStream(
                new Joined(
                    String.valueOf((char) 13) + (char) 10, lines
                ).toString(),
                StandardCharsets.UTF_8
            )
        );
    }

    private static InputStream stream(final String data) {
        return new ChunkedInputStream(
            IOUtils.toInputStream(
                new Joined(
                    String.valueOf((char) 13) + (char) 10,
                    Integer.toHexString(data.length()),
                    data,
                    "0",
                    ""
                ).toString(),
                StandardCharsets.UTF_8
            )
        );
    }

    private static InputStream multiStream(
        final String first, final String second, final String third
    ) {
        return new ChunkedInputStream(
            IOUtils.toInputStream(
                new Joined(
                    String.valueOf((char) 13) + (char) 10,
                    Integer.toHexString(first.length()),
                    first,
                    Integer.toHexString(second.length()),
                    second,
                    Integer.toHexString(third.length()),
                    third,
                    "0",
                    ""
                ).toString(),
                StandardCharsets.UTF_8
            )
        );
    }
}
