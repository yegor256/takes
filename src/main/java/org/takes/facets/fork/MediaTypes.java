/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.facets.fork;

import java.util.SortedSet;
import java.util.TreeSet;
import lombok.EqualsAndHashCode;
import lombok.ToString;
import org.cactoos.Text;
import org.cactoos.text.Lowered;
import org.cactoos.text.Split;
import org.cactoos.text.UncheckedText;

/**
 * Media types.
 *
 * <p>The class is immutable and thread-safe.</p>
 *
 * @see org.takes.facets.fork.FkTypes
 * @since 0.6
 */
@ToString
@EqualsAndHashCode
final class MediaTypes {

    /**
     * Set of types.
     */
    private final SortedSet<MediaType> list;

    /**
     * Ctor.
     */
    MediaTypes() {
        this("");
    }

    /**
     * Ctor.
     *
     * @param text Text to parse
     */
    MediaTypes(final String text) {
        this(new TreeSet<>(new Bag(text)));
    }

    /**
     * Ctor.
     *
     * @param types Set of types
     */
    MediaTypes(final SortedSet<MediaType> types) {
        this.list = new TreeSet<>(types);
    }

    /**
     * Contains any of these types?
     *
     * @param types Types
     * @return TRUE if any of these types are present inside this.list
     */
    boolean contains(final MediaTypes types) {
        boolean contains = false;
        for (final MediaType type : types.list) {
            if (this.contains(type)) {
                contains = true;
                break;
            }
        }
        return contains;
    }

    /**
     * Contains this type?
     *
     * @param type Type
     * @return TRUE if this type is present inside this.list
     */
    boolean contains(final MediaType type) {
        boolean contains = false;
        for (final MediaType mine : this.list) {
            if (mine.matches(type)) {
                contains = true;
                break;
            }
        }
        return contains;
    }

    /**
     * Accepts any of these types, when this is a list of an "Accept" header?
     *
     * <p>A quality value of zero means "not acceptable". The most specific of
     * the matching types decides, see RFC 9110, sections 12.4.2 and 12.5.1.</p>
     *
     * @param types Types
     * @return TRUE if at least one of these types is acceptable
     */
    boolean accepts(final MediaTypes types) {
        boolean accepts = false;
        for (final MediaType type : types.list) {
            if (this.accepts(type)) {
                accepts = true;
                break;
            }
        }
        return accepts;
    }

    /**
     * Merge with this one.
     *
     * @param types Types
     * @return Merged list
     */
    MediaTypes merge(final MediaTypes types) {
        final SortedSet<MediaType> set = new TreeSet<>();
        set.addAll(this.list);
        set.addAll(types.list);
        return new MediaTypes(set);
    }

    /**
     * Is it empty?
     *
     * @return TRUE if empty
     */
    boolean isEmpty() {
        return this.list.isEmpty();
    }

    static SortedSet<MediaType> parse(final String text) {
        final SortedSet<MediaType> list = new TreeSet<>();
        final Iterable<Text> parts = new Split(
            new UncheckedText(new Lowered(text)),
            ","
        );
        for (final Text part : parts) {
            final String name = new UncheckedText(part).asString();
            if (!name.isEmpty()) {
                list.add(new MediaType(name));
            }
        }
        return list;
    }

    private boolean accepts(final MediaType type) {
        boolean accepts = false;
        int best = -1;
        for (final MediaType mine : this.list) {
            if (mine.matches(type) && mine.specificity() >= best) {
                accepts = !mine.rejected()
                    || accepts && mine.specificity() == best;
                best = mine.specificity();
            }
        }
        return accepts;
    }
}
