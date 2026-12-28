/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import java.io.IOException;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.List;
import java.util.regex.Pattern;
import org.takes.Response;
import org.takes.rs.RsHeaders;
import org.takes.rs.RsPrint;
import org.takes.rs.RsStatus;

/**
 * Delivery of a response to a connection that is meant to be kept.
 *
 * <p>On a kept connection the client finds the end of a response from
 * its head alone, so a body that is not the one the head declared puts
 * the connection out of step: the surplus is taken for the start of the
 * next response. This object prints the head, then no more of the body
 * than the head declared: nothing after a 204 or a 304, as many bytes as
 * Content-Length otherwise. It then tells whether the body was exactly
 * the declared one, and when it was not, the connection must be closed
 * even though the head has already promised to keep it. A body sent
 * under Transfer-Encoding delimits itself and is printed as it is.</p>
 *
 * @since 1.20
 * @todo #1748:30min Check the framing of a chunked response too. A body
 *  sent under Transfer-Encoding: chunked is trusted to be encoded by the
 *  take, so one that is not, or that goes on after its last chunk, still
 *  puts a kept connection out of step.
 */
final class Delivery {

    /**
     * Length made of digits alone, small enough to be a long.
     */
    private static final Pattern NUMBER = Pattern.compile("\\d{1,18}");

    /**
     * Response to deliver.
     */
    private final Response response;

    /**
     * Ctor.
     *
     * @param res Response to deliver
     */
    Delivery(final Response res) {
        this.response = res;
    }

    /**
     * Print the response and tell whether its body was the declared one.
     *
     * @param output Output of the connection
     * @return TRUE if the connection is still in step with the client
     * @throws IOException If printing fails
     */
    boolean exact(final OutputStream output) throws IOException {
        final RsPrint print = new RsPrint(this.response);
        print.printHead(output);
        final RsHeaders headers = new RsHeaders.Base(this.response);
        final int status = new RsStatus.Base(this.response).status();
        final boolean exact;
        if (status == HttpURLConnection.HTTP_NO_CONTENT
            || status == HttpURLConnection.HTTP_NOT_MODIFIED) {
            exact = Delivery.capped(print, output, 0L);
        } else if (headers.header("Transfer-Encoding").isEmpty()) {
            exact = Delivery.sized(
                print, output, headers.header("Content-Length")
            );
        } else {
            print.printBody(output);
            exact = true;
        }
        return exact;
    }

    private static boolean sized(final RsPrint print,
        final OutputStream output, final List<String> lengths)
        throws IOException {
        final boolean exact;
        if (lengths.size() == 1
            && Delivery.NUMBER.matcher(lengths.get(0)).matches()) {
            exact = Delivery.capped(
                print, output, Long.parseLong(lengths.get(0))
            );
        } else {
            print.printBody(output);
            exact = false;
        }
        return exact;
    }

    private static boolean capped(final RsPrint print,
        final OutputStream output, final long length) throws IOException {
        final CapOutputStream cap = new CapOutputStream(output, length);
        print.printBody(cap);
        return cap.exact();
    }
}
