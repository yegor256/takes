/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Output stream that lets through no more bytes than its cap.
 *
 * <p>The head of a response promises a body of a certain length, and on
 * a kept connection the client takes every byte beyond that length for
 * the start of the next response. This stream forwards the bytes written
 * to it up to the cap and silently drops the rest, while counting all of
 * them, so it can tell afterwards whether exactly as many bytes as
 * promised were offered.</p>
 *
 * <p>The class is thread-safe.</p>
 *
 * @since 1.20
 */
final class CapOutputStream extends OutputStream {

    /**
     * Stream that gets the bytes within the cap.
     */
    private final OutputStream origin;

    /**
     * The most bytes to let through.
     */
    private final long cap;

    /**
     * How many bytes were offered so far.
     */
    private final AtomicLong offered;

    /**
     * Ctor.
     *
     * @param stream Stream that gets the bytes within the cap
     * @param length The most bytes to let through
     */
    CapOutputStream(final OutputStream stream, final long length) {
        super();
        this.origin = stream;
        this.cap = length;
        this.offered = new AtomicLong();
    }

    @Override
    public void write(final int data) throws IOException {
        if (this.offered.getAndIncrement() < this.cap) {
            this.origin.write(data);
        }
    }

    @Override
    public void write(final byte[] buf, final int off, final int len)
        throws IOException {
        final long room = this.cap - this.offered.getAndAdd(len);
        if (room > 0L) {
            this.origin.write(buf, off, (int) Math.min(len, room));
        }
    }

    @Override
    public void flush() throws IOException {
        this.origin.flush();
    }

    /**
     * Were exactly as many bytes offered as the cap allows?
     *
     * @return TRUE if the bytes offered so far match the cap
     */
    boolean exact() {
        return this.offered.get() == this.cap;
    }
}
