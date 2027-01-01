/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rs;

import java.util.regex.Pattern;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.cactoos.Scalar;
import org.cactoos.iterable.IterableOf;
import org.cactoos.iterable.Joined;
import org.cactoos.text.FormattedText;
import org.cactoos.text.UncheckedText;
import org.takes.Response;

/**
 * Response decorator that adds a single header to an HTTP response.
 *
 * <p>This decorator appends one additional header to an existing response.
 * It validates header format according to RFC 7230 and provides multiple
 * constructor overloads for different header specification methods.
 * The decorator does not check for duplicate headers - it simply adds
 * the new header to the existing ones.</p>
 *
 * <p><strong>Note:</strong> If you need to replace an existing header
 * rather than add a duplicate, combine this decorator with
 * {@link org.takes.rs.RsWithoutHeader}:</p>
 * <pre>new RsWithHeader(
 *   new RsWithoutHeader(res, "Content-Type"),
 *   "Content-Type", "application/json"
 * )</pre>
 *
 * <p>The class is immutable and thread-safe.</p>
 *
 * @since 0.1
 */
@ToString(callSuper = true)
@EqualsAndHashCode(callSuper = true)
public final class RsWithHeader extends RsWrap {

    /**
     * Pattern for all other lines in the head. The value part accepts
     * the printable ASCII characters and the non-ASCII Unicode scalar
     * values, because RFC 7230 defines <a href="https://datatracker.ietf.org/doc/html/rfc7230#section-3.2">field-content</a>
     * as VCHAR or obs-text, while the surrogate code points
     * U+D800&ndash;U+DFFF are excluded, since they cannot be encoded
     * in UTF-8 without replacement.
     */
    private static final Pattern HEADER = Pattern.compile(
        "[a-zA-Z0-9\\-]+:[\\p{Print}\\x{80}-\\x{D7FF}\\x{E000}-\\x{10FFFF}]+"
    );

    /**
     * Ctor.
     *
     * @param hdr Header
     * @since 0.8
     */
    public RsWithHeader(final CharSequence hdr) {
        this(new RsEmpty(), hdr);
    }

    /**
     * Ctor.
     *
     * @param name Header name
     * @param value Header value
     * @since 0.8
     */
    public RsWithHeader(final CharSequence name, final CharSequence value) {
        this(new RsEmpty(), name, value);
    }

    /**
     * Ctor.
     *
     * @param res Original response
     * @param name Header name
     * @param value Header value
     */
    public RsWithHeader(final Response res, final CharSequence name,
        final CharSequence value) {
        this(res, new HeaderText(name, value));
    }

    /**
     * Ctor.
     *
     * @param res Original response
     * @param header Header to add
     */
    public RsWithHeader(final Response res, final CharSequence header) {
        this(res, () -> header);
    }

    /**
     * Ctor.
     *
     * @param res Original response
     * @param header Header to add
     */
    public RsWithHeader(final Response res, final Scalar<CharSequence> header) {
        super(
            new ResponseOf(
                () -> RsWithHeader.extend(res.head(), header.value().toString()),
                res::body
            )
        );
    }

    private static Iterable<String> extend(final Iterable<String> head,
        final String header) {
        if (!RsWithHeader.HEADER.matcher(header).matches()) {
            throw new IllegalArgumentException(
                new UncheckedText(
                    new FormattedText(
                        "header line of HTTP response \"%s\" doesn't match \"%s\" regular expression, but it should, according to RFC 7230",
                        header, RsWithHeader.HEADER
                    )
                ).asString()
            );
        }
        return new Joined<String>(head, new IterableOf<>(header));
    }
}
