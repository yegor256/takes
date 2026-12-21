/*
 * SPDX-FileCopyrightText: Copyright (c) 2014-2026 Yegor Bugayenko
 * SPDX-License-Identifier: MIT
 */
package org.takes.rs;

import java.io.File;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import org.apache.commons.io.IOUtils;
import org.hamcrest.MatcherAssert;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.takes.misc.StateAwareInputStream;

/**
 * Test case for {@link RsVelocity}.
 *
 * @since 0.1
 */
final class RsVelocityTest {

    @Test
    void buildsTextResponse() throws IOException {
        MatcherAssert.assertThat(
            "Velocity template must substitute variables correctly",
            IOUtils.toString(
                new RsVelocity(
                    "hello, ${name}!",
                    new RsVelocityPair("name", "Jeffrey")
                ).body(),
                StandardCharsets.UTF_8
            ),
            Matchers.equalTo("hello, Jeffrey!")
        );
    }

    @Test
    void closesTemplateInputStream() throws IOException {
        final StateAwareInputStream stream = new StateAwareInputStream(
            IOUtils.toInputStream("hello, world!", StandardCharsets.UTF_8)
        );
        new RsVelocity(stream, Collections.emptyMap()).body();
        MatcherAssert.assertThat(
            "Template input stream must be closed after processing",
            stream.isClosed(),
            Matchers.is(true)
        );
    }

    @Test
    void useTemplateFolder() throws IOException, URISyntaxException {
        MatcherAssert.assertThat(
            "Velocity template from resource folder must render correctly",
            IOUtils.toString(
                new RsVelocity(
                    new File(
                        RsVelocityTest.class.getResource("/vtl").toURI()
                    ).getPath(),
                    RsVelocityTest.class.getResourceAsStream(
                        "/vtl/simple.vm"
                    ),
                    new HashMap<>()
                ).body(),
                StandardCharsets.UTF_8
            ),
            Matchers.equalTo(String.format("Hello World!%c", (char) 10))
        );
    }
}
