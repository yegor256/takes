/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.http;

import com.jcabi.http.request.JdkRequest;
import com.jcabi.http.response.RestResponse;
import java.io.File;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import org.apache.commons.io.FileUtils;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.takes.facets.fork.FkRegex;
import org.takes.facets.fork.TkFork;

/**
 * Test case for {@link FtCli}.
 *
 * @since 0.1
 */
@SuppressWarnings("PMD.UnnecessaryLocalRule")
final class FtCliTest {

    @Test
    @Tag("deep")
    void understandsCommandLineArgs(@TempDir final Path temp) throws Exception {
        final CountDownLatch ready = new CountDownLatch(1);
        final Exit exit = () -> {
            ready.countDown();
            return false;
        };
        final File file = temp.toFile();
        file.delete();
        final Thread thread = new Thread(
            () -> {
                try {
                    new FtCli(
                        new TkFork(new FkRegex("/", "hello!")),
                        String.format("--port=%s", file.getAbsoluteFile()),
                        "--threads=1",
                        "--lifetime=4000"
                    ).start(exit);
                } catch (final IOException ex) {
                    throw new IllegalStateException(ex);
                }
            }
        );
        thread.start();
        ready.await();
        final int port = Integer.parseInt(
            FileUtils.readFileToString(file, StandardCharsets.UTF_8)
        );
        new JdkRequest(String.format("http://localhost:%d", port))
            .fetch()
            .as(RestResponse.class)
            .assertStatus(HttpURLConnection.HTTP_OK)
            .assertBody(Matchers.startsWith("hello"));
        try {
            thread.join();
        } catch (final InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    @Test
    @Tag("deep")
    void tellsClientToCloseConnection(@TempDir final Path temp)
        throws Exception {
        final CountDownLatch ready = new CountDownLatch(1);
        final File file = temp.toFile();
        file.delete();
        final Thread thread = new Thread(
            () -> {
                try {
                    new FtCli(
                        new TkFork(new FkRegex("/", "bye ♣")),
                        String.format("--port=%s", file.getAbsoluteFile()),
                        "--threads=1",
                        "--lifetime=3000"
                    ).start(
                        () -> {
                            ready.countDown();
                            return false;
                        }
                    );
                } catch (final IOException ex) {
                    throw new IllegalStateException(ex);
                }
            }
        );
        thread.setDaemon(true);
        thread.start();
        ready.await();
        try (
            Socket socket = new Socket(
                "localhost",
                Integer.parseInt(
                    FileUtils.readFileToString(file, StandardCharsets.UTF_8)
                )
            )
        ) {
            final MkClient client = new MkClient(socket);
            client.send("GET / HTTP/1.1", "Host: localhost", "", "");
            MatcherAssert.assertThat(
                "FtCli did not tell the client to close the connection",
                client.rest(),
                Matchers.containsString("Connection: close")
            );
        }
    }
}
