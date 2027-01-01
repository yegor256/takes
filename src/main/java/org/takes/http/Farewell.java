/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.IOException;
import java.io.InputStream;
import java.net.Socket;

/**
 * Last moments of a connection that is about to be closed.
 *
 * <p>Closing a socket while bytes sent by the client are still unread
 * makes the kernel reset the connection, and the client may then lose
 * the response it has not read yet. This object takes those bytes away
 * first: it reads what is left of a request body, drops the bytes
 * already received, or, when a request could not be read at all, shuts
 * the output down and reads until the client closes. All the reading of
 * one farewell shares a single budget, so a client that never stops
 * sending cannot hold the thread, and nothing is thrown, since a
 * connection that breaks while being closed is simply closed.</p>
 *
 * @since 1.20
 */
final class Farewell {

    /**
     * Input of the connection.
     */
    private final InputStream input;

    /**
     * Socket of the connection.
     */
    private final Socket socket;

    /**
     * How long the reading may take, in milliseconds.
     */
    private final long budget;

    /**
     * Ctor.
     *
     * @param input Input of the connection
     * @param socket Socket of the connection
     */
    Farewell(final InputStream input, final Socket socket) {
        this(input, socket, 2000L);
    }

    /**
     * Ctor.
     *
     * @param input Input of the connection
     * @param socket Socket of the connection
     * @param budget How long the reading may take, in milliseconds
     */
    Farewell(final InputStream input, final Socket socket, final long budget) {
        this.input = input;
        this.socket = socket;
        this.budget = budget;
    }

    /**
     * Read what is left of a request body, then drop the bytes already
     * received after it.
     *
     * @param body Body of the request
     */
    void drain(final InputStream body) {
        final long deadline = System.currentTimeMillis() + this.budget;
        this.read(body, deadline);
        this.drop(deadline);
    }

    /**
     * Drop the bytes already received, without waiting for more.
     */
    void discard() {
        this.drop(System.currentTimeMillis() + this.budget);
    }

    /**
     * Shut the output down and read until the client closes.
     */
    void linger() {
        if (this.shut()) {
            this.read(this.input, System.currentTimeMillis() + this.budget);
        }
    }

    private void read(final InputStream stream, final long deadline) {
        final byte[] buf = new byte[8192];
        int count = 0;
        long remaining = deadline - System.currentTimeMillis();
        while (count >= 0 && remaining > 0L) {
            count = this.awaited(stream, buf, remaining);
            remaining = deadline - System.currentTimeMillis();
        }
    }

    private void drop(final long deadline) {
        final byte[] buf = new byte[8192];
        int count = this.received(buf);
        while (count > 0 && System.currentTimeMillis() < deadline) {
            count = this.received(buf);
        }
    }

    private int received(final byte[] buf) {
        int count;
        try {
            if (this.input.available() > 0) {
                count = this.input.read(buf);
            } else {
                count = -1;
            }
        } catch (final IOException ex) {
            count = -1;
        }
        return count;
    }

    private boolean shut() {
        boolean shut;
        try {
            this.socket.shutdownOutput();
            shut = true;
        } catch (final IOException | UnsupportedOperationException ex) {
            shut = false;
        }
        return shut;
    }

    private int awaited(final InputStream stream, final byte[] buf,
        final long remaining) {
        int count;
        try {
            this.socket.setSoTimeout(Math.toIntExact(remaining));
            count = stream.read(buf);
        } catch (final IOException ex) {
            count = -1;
        }
        return count;
    }
}
