/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rs;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.cactoos.Text;
import org.cactoos.text.FormattedText;
import org.cactoos.text.UncheckedText;
import org.takes.Printable;
import org.takes.Response;

/**
 * Response decorator that provides text representation and printing capabilities.
 *
 * <p>This decorator converts HTTP responses to their textual representation,
 * including both headers and body content. It provides methods to print
 * the complete response, just the headers, or just the body to various
 * output destinations. The implementation validates HTTP format compliance
 * and handles proper CRLF line endings as required by HTTP specification.</p>
 *
 * <p>The class is immutable and thread-safe.</p>
 *
 * @since 0.1
 */
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public final class RsPrint extends RsWrap implements Text, Printable {

    /**
     * Pattern for first line.
     */
    private static final Pattern FIRST = Pattern.compile(
        "HTTP/1\\.1 \\d{3} [a-zA-Z- ]+"
    );

    /**
     * Pattern for all other lines in the head. The value part accepts
     * the printable ASCII characters and the non-ASCII Unicode scalar
     * values, because RFC 7230 defines <a href="https://datatracker.ietf.org/doc/html/rfc7230#section-3.2">field-content</a>
     * as VCHAR or obs-text, while the surrogate code points
     * U+D800&ndash;U+DFFF are excluded, since they cannot be encoded
     * in UTF-8 without replacement.
     */
    private static final Pattern OTHERS = Pattern.compile(
        "[a-zA-Z0-9\\-]+:[\\p{Print}\\x{80}-\\x{D7FF}\\x{E000}-\\x{10FFFF}]+"
    );

    /**
     * Ctor.
     *
     * @param res Original response
     */
    public RsPrint(final Response res) {
        super(res);
    }

    @Override
    public String asString() throws Exception {
        return this.print();
    }

    @Override
    public String print() throws IOException {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        this.print(baos);
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    @Override
    public String printBody() throws IOException {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        this.printBody(baos);
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    @Override
    public String printHead() throws IOException {
        final ByteArrayOutputStream baos = new ByteArrayOutputStream();
        this.printHead(baos);
        return new String(baos.toByteArray(), StandardCharsets.UTF_8);
    }

    @Override
    public void print(final OutputStream output) throws IOException {
        this.printHead(output);
        this.printBody(output);
    }

    @Override
    public void printHead(final OutputStream output) throws IOException {
        final String eol = new String(
            new char[]{(char) 13, (char) 10}
        );
        final Writer writer =
            new OutputStreamWriter(output, StandardCharsets.UTF_8);
        int pos = 0;
        for (final String line : this.head()) {
            if (pos == 0 && !RsPrint.FIRST.matcher(line).matches()) {
                throw new IllegalArgumentException(
                    new UncheckedText(
                        new FormattedText(
                            "First line of HTTP response \"%s\" doesn't match \"%s\" regular expression, but it should, according to RFC 7230",
                            line, RsPrint.FIRST
                        )
                    ).asString()
                );
            }
            if (pos > 0 && !RsPrint.OTHERS.matcher(line).matches()) {
                throw new IllegalArgumentException(
                    new UncheckedText(
                        new FormattedText(
                            "Header line #%d of HTTP response \"%s\" doesn't match \"%s\" regular expression, but it should, according to RFC 7230",
                            pos + 1, line, RsPrint.OTHERS
                        )
                    ).asString()
                );
            }
            writer.append(line);
            writer.append(eol);
            ++pos;
        }
        writer.append(eol);
        writer.flush();
    }

    @Override
    public void printBody(final OutputStream output) throws IOException {
        try (InputStream body = this.body()) {
            final byte[] buf = new byte[4096];
            while (true) {
                final int bytes = body.read(buf);
                if (bytes < 0) {
                    break;
                }
                output.write(buf, 0, bytes);
            }
        }
    }
}
