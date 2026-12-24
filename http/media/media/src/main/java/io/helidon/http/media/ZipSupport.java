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

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.OptionalLong;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import io.helidon.common.Api;
import io.helidon.common.GenericType;
import io.helidon.http.Headers;

/**
 * Media support for reading a ZIP archive as a {@code Stream<ZipEntryEntity>}.
 * The archive is read lazily as the stream is consumed; close the stream to release the entity.
 *
 * @see io.helidon.http.media.ZipEntryEntity
 */
@SuppressWarnings({"unchecked", "rawtypes"})
@Api.Preview
@Api.Since("28.0.0")
public final class ZipSupport implements MediaSupport {
    private static final GenericType<Stream<ZipEntryEntity>> TYPE = new GenericType<>() { };
    private static final EntityReader READER = new ZipReader();

    private ZipSupport() {
    }

    /**
     * Create a new media support for reading ZIP archive entries.
     *
     * @return a new media support
     */
    public static MediaSupport create() {
        return new ZipSupport();
    }

    @Override
    public String name() {
        return "zip";
    }

    @Override
    public String type() {
        return "zip";
    }

    @Override
    public <T> ReaderResponse<T> reader(GenericType<T> type, Headers requestHeaders) {
        return reader(type);
    }

    @Override
    public <T> ReaderResponse<T> reader(GenericType<T> type, Headers requestHeaders, Headers responseHeaders) {
        return reader(type);
    }

    private static <T> ReaderResponse<T> reader(GenericType<T> type) {
        if (TYPE.equals(type)) {
            return new ReaderResponse<>(SupportLevel.SUPPORTED, () -> READER);
        }
        return ReaderResponse.unsupported();
    }

    private static final class ZipReader implements EntityReader<Stream<ZipEntryEntity>> {
        @Override
        public boolean streaming() {
            return true;
        }

        @Override
        public Stream<ZipEntryEntity> read(GenericType<Stream<ZipEntryEntity>> type, InputStream stream, Headers headers) {
            return entries(stream);
        }

        @Override
        public Stream<ZipEntryEntity> read(GenericType<Stream<ZipEntryEntity>> type,
                                           InputStream stream,
                                           Headers requestHeaders,
                                           Headers responseHeaders) {
            return entries(stream);
        }

        private static Stream<ZipEntryEntity> entries(InputStream stream) {
            ZipInputStream zip = new ZipInputStream(stream);
            InputStream content = new FilterInputStream(zip) {
                @Override
                public void close() {
                    // the archive is closed with the stream of entries
                }
            };
            var entries = new Spliterators.AbstractSpliterator<ZipEntryEntity>(Long.MAX_VALUE,
                                                                               Spliterator.ORDERED
                                                                                       | Spliterator.NONNULL) {
                @Override
                public boolean tryAdvance(Consumer<? super ZipEntryEntity> action) {
                    ZipEntry entry;
                    try {
                        entry = zip.getNextEntry();
                    } catch (IOException e) {
                        close(zip);
                        throw new UncheckedIOException(e);
                    }
                    if (entry == null) {
                        close(zip);
                        return false;
                    }
                    action.accept(new Entry(entry, content));
                    return true;
                }
            };
            return StreamSupport.stream(entries, false).onClose(() -> close(zip));
        }

        private static void close(ZipInputStream zip) {
            try {
                zip.close();
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private static final class Entry implements ZipEntryEntity {
        private final ZipEntry entry;
        private final InputStream content;

        private Entry(ZipEntry entry, InputStream content) {
            this.entry = entry;
            this.content = content;
        }

        @Override
        public String name() {
            return entry.getName();
        }

        @Override
        public boolean directory() {
            return entry.isDirectory();
        }

        @Override
        public OptionalLong size() {
            long size = entry.getSize();
            return size < 0 ? OptionalLong.empty() : OptionalLong.of(size);
        }

        @Override
        public InputStream content() {
            return content;
        }

        @Override
        public String toString() {
            return entry.getName();
        }
    }
}
