/*
 * Copyright (c) 2026 Oracle and/or its affiliates.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.helidon.http.media;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import io.helidon.common.GenericType;
import io.helidon.http.WritableHeaders;

import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ZipSupportTest {
    private static final GenericType<Stream<ZipEntryEntity>> ENTRIES = new GenericType<>() { };

    @Test
    void readsEntriesFromDefaultMediaContext() throws IOException {
        byte[] zip = zip();
        var closed = new boolean[1];
        InputStream in = new ByteArrayInputStream(zip) {
            @Override
            public void close() {
                closed[0] = true;
            }
        };
        var headers = WritableHeaders.create();
        EntityReader<Stream<ZipEntryEntity>> reader = MediaContext.create().reader(ENTRIES, headers);
        List<String> entries = new ArrayList<>();

        assertThat(reader.streaming(), is(true));
        try (Stream<ZipEntryEntity> stream = reader.read(ENTRIES, in, headers)) {
            stream.forEach(entry -> {
                try {
                    String content = new String(entry.content().readAllBytes(), StandardCharsets.UTF_8);
                    entries.add(entry.name() + "|" + entry.directory() + "|" + entry.size() + "|" + content);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
        }

        assertThat(entries, contains("dir/|true|OptionalLong[0]|",
                                     "dir/stored.txt|false|OptionalLong[5]|hello",
                                     "deflated.txt|false|OptionalLong[6]|world!"));
        assertThat(closed[0], is(true));
    }

    @Test
    void skipsUnreadEntryContent() throws IOException {
        var headers = WritableHeaders.create();
        try (Stream<ZipEntryEntity> stream = ZipSupport.create().reader(ENTRIES, headers, headers).supplier().get()
                .read(ENTRIES, new ByteArrayInputStream(zip()), headers, headers)) {
            assertThat(stream.map(ZipEntryEntity::name).toList(),
                       contains("dir/", "dir/stored.txt", "deflated.txt"));
        }
    }

    @Test
    void doesNotSupportOtherTypes() {
        var headers = WritableHeaders.create();

        assertThat(ZipSupport.create().reader(GenericType.STRING, headers).support(),
                   is(MediaSupport.SupportLevel.NOT_SUPPORTED));
        assertThat(ZipSupport.create().writer(ENTRIES, headers).support(),
                   is(MediaSupport.SupportLevel.NOT_SUPPORTED));
    }

    @Test
    void failsOnTruncatedArchive() throws IOException {
        var headers = WritableHeaders.create();
        byte[] content = new byte[10000];
        new Random(0).nextBytes(content);
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry("random.bin"));
            zip.write(content);
        }
        byte[] truncated = Arrays.copyOf(out.toByteArray(), 1000);
        Stream<ZipEntryEntity> stream = ZipSupport.create().reader(ENTRIES, headers).supplier().get()
                .read(ENTRIES, new ByteArrayInputStream(truncated), headers);

        assertThrows(UncheckedIOException.class, stream::toList);
    }

    private static byte[] zip() throws IOException {
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            ZipEntry dir = new ZipEntry("dir/");
            dir.setMethod(ZipEntry.STORED);
            dir.setSize(0);
            dir.setCrc(0);
            zip.putNextEntry(dir);
            zip.closeEntry();

            byte[] hello = "hello".getBytes(StandardCharsets.UTF_8);
            ZipEntry stored = new ZipEntry("dir/stored.txt");
            stored.setMethod(ZipEntry.STORED);
            stored.setSize(hello.length);
            var crc = new CRC32();
            crc.update(hello);
            stored.setCrc(crc.getValue());
            zip.putNextEntry(stored);
            zip.write(hello);
            zip.closeEntry();

            zip.putNextEntry(new ZipEntry("deflated.txt"));
            zip.write("world!".getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return out.toByteArray();
    }
}
