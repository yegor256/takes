/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rq;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.cactoos.text.FormattedText;
import org.cactoos.text.UncheckedText;

/**
 * Input stream that decodes HTTP chunked transfer encoding.
 *
 * <p>This input stream implementation reads and decodes HTTP request bodies
 * that use chunked transfer encoding as specified in RFC 2616. It handles
 * the chunk size parsing (including hexadecimal format and optional comments),
 * CRLF validation, and proper end-of-stream detection when the final
 * zero-length chunk is encountered. It then reads the trailer section
 * too, up to and including the empty line that ends the message, or up
 * to the end of the stream, so the next message on the same connection
 * starts where it should. A chunk size that is not made of hex digits
 * alone, a trailer line that does not end with CRLF, and a trailer
 * section larger than 8192 bytes are rejected, and so is every read that
 * follows, so nothing left of a rejected body is ever taken for the next
 * message.</p>
 *
 * <p>The implementation includes a finite state machine for robust parsing
 * of chunk headers and handles quoted strings within chunk extensions.</p>
 *
 * @see <a href="https://www.w3.org/Protocols/rfc2616/rfc2616-sec3.html#sec3.6.1">Chunked Transfer Coding</a>
 * @since 0.31.2
 */
final class ChunkedInputStream extends InputStream {

    /**
     * Chunk size made of hex digits alone, with optional extensions.
     */
    private static final Pattern SIZE = Pattern.compile(
        "([0-9a-fA-F]+)[ \\t]*(?:;.*)?"
    );

    /**
     * The largest trailer section accepted, in bytes.
     */
    private static final int TRAILER = 8192;

    /**
     * The inputstream that we're wrapping.
     */
    private final InputStream origin;

    /**
     * The chunk size.
     */
    private int size;

    /**
     * The current position within the current chunk.
     */
    private int pos;

    /**
     * True if we'are at the beginning of stream.
     */
    private boolean bof;

    /**
     * True if we've reached the end of stream.
     */
    private boolean eof;

    /**
     * How many bytes of the trailer section were read.
     */
    private int tail;

    /**
     * True if the body was rejected, or is being read right now.
     */
    private boolean broken;

    /**
     * Ctor.
     *
     * @param stream The raw input stream
     */
    ChunkedInputStream(final InputStream stream) {
        super();
        this.bof = true;
        this.origin = stream;
    }

    @Override
    public int read() throws IOException {
        if (!this.eof && this.pos >= this.size) {
            this.nextChunk();
        }
        final int result;
        if (this.eof) {
            result = -1;
        } else {
            ++this.pos;
            result = this.origin.read();
        }
        return result;
    }

    @Override
    public int read(final byte[] buf, final int off, final int len)
        throws IOException {
        if (!this.eof && this.pos >= this.size) {
            this.nextChunk();
        }
        final int result;
        if (this.eof) {
            result = -1;
        } else {
            final int shift = Math.min(len, this.size - this.pos);
            final int count = this.origin.read(buf, off, shift);
            this.pos += count;
            if (shift == len) {
                result = len;
            } else {
                result = shift + Math.max(
                    this.read(
                        buf,
                        off + shift,
                    len - shift
                    ), 0
                );
            }
        }
        return result;
    }

    @Override
    public int read(final byte[] buf) throws IOException {
        return this.read(buf, 0, buf.length);
    }

    private void readCrlf() throws IOException {
        final int crsymbol = this.origin.read();
        final int lfsymbol = this.origin.read();
        if (crsymbol != '\r' || lfsymbol != '\n') {
            throw new IOException(
                new UncheckedText(
                    new FormattedText(
                        "%s %d%s%d",
                        "CRLF expected at end of chunk: ",
                        crsymbol,
                        "/",
                        lfsymbol
                    )
                ).asString()
            );
        }
    }

    private void nextChunk() throws IOException {
        if (this.broken) {
            throw new IOException(
                "Chunked body was rejected, nothing more can be read"
            );
        }
        this.broken = true;
        if (this.bof || this.size > 0) {
            if (!this.bof) {
                this.readCrlf();
            }
            this.size = ChunkedInputStream.chunkSize(this.origin);
            this.bof = false;
            this.pos = 0;
        }
        if (this.size == 0) {
            this.trailer();
            this.eof = true;
        }
        this.broken = false;
    }

    private void trailer() throws IOException {
        int length = this.tailLine();
        while (length > 0) {
            length = this.tailLine();
        }
    }

    private int tailLine() throws IOException {
        int length = 0;
        int next = this.tailed();
        while (next >= 0 && next != '\r' && next != '\n') {
            ++length;
            next = this.tailed();
        }
        if (next == '\n' || next == '\r' && this.tailed() != '\n') {
            throw new IOException(
                "Trailer line of chunked body must end with CRLF"
            );
        }
        return length;
    }

    private int tailed() throws IOException {
        if (this.tail >= ChunkedInputStream.TRAILER) {
            throw new IOException(
                new UncheckedText(
                    new FormattedText(
                        "Trailer section of chunked body exceeds %d bytes",
                        ChunkedInputStream.TRAILER
                    )
                ).asString()
            );
        }
        ++this.tail;
        return this.origin.read();
    }

    private static int chunkSize(final InputStream stream) throws IOException {
        final String line = ChunkedInputStream.sizeLine(stream)
            .toString(Charset.defaultCharset());
        final Matcher matcher = ChunkedInputStream.SIZE.matcher(line);
        try {
            if (!matcher.matches()) {
                throw new NumberFormatException("Not hex digits alone");
            }
            return Integer.parseInt(matcher.group(1), 16);
        } catch (final NumberFormatException ex) {
            throw new IOException(
                new UncheckedText(
                    new FormattedText("Bad chunk size: %s", line)
                ).asString(),
                ex
            );
        }
    }

    /**
     * Possible states of FSM that used to find chunk size.
     */
    private enum State {

        /**
         * Normal.
         */
        NORMAL,
        /**
         * If \r was scanned.
         */
        R,
        /**
         * Inside quoted string.
         */
        QUOTED_STRING,
        /**
         * End.
         */
        END
    }

    private static ByteArrayOutputStream sizeLine(final InputStream stream)
        throws IOException {
        State state = State.NORMAL;
        final ByteArrayOutputStream result = new ByteArrayOutputStream();
        while (state != State.END) {
            state = next(stream, state, result);
        }
        return result;
    }

    private static State next(final InputStream stream, final State state,
        final ByteArrayOutputStream line) throws IOException {
        final int next = stream.read();
        if (next == -1) {
            throw new IOException("chunked stream ended unexpectedly");
        }
        final State result;
        if (state == State.NORMAL) {
            result = nextNormal(state, line, next);
        } else if (state == State.R) {
            if (next != '\n') {
                throw new IOException(
                    new UncheckedText(
                        new FormattedText(
                            "%s%s",
                            "Protocol violation: Unexpected",
                            " single newline character in chunk size"
                        )
                    ).asString()
                );
            }
            result = State.END;
        } else if (state == State.QUOTED_STRING) {
            result = nextQuoted(stream, state, line, next);
        } else {
            throw new IllegalStateException("Bad state");
        }
        return result;
    }

    private static State nextNormal(final State state,
        final ByteArrayOutputStream line, final int next) {
        final State result;
        if (next == '\r') {
            result = State.R;
        } else if (next == '\"') {
            result = State.QUOTED_STRING;
        } else {
            result = state;
            line.write(next);
        }
        return result;
    }

    private static State nextQuoted(final InputStream stream, final State state,
        final ByteArrayOutputStream line, final int next)
        throws IOException {
        final State result;
        if (next == '\\') {
            result = state;
            line.write(stream.read());
        } else if (next == '\"') {
            result = State.NORMAL;
        } else {
            result = state;
            line.write(next);
        }
        return result;
    }
}
