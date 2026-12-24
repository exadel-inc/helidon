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

import java.io.InputStream;
import java.util.OptionalLong;

import io.helidon.common.Api;

/**
 * A single entry of a ZIP archive read from an HTTP entity.
 * Entries are read as a {@link java.util.stream.Stream} using {@link io.helidon.http.media.ZipSupport}:
 * <pre>{@code
 * try (Stream<ZipEntryEntity> entries = request.content().as(new GenericType<Stream<ZipEntryEntity>>() { })) {
 *     entries.forEach(entry -> store(entry.name(), entry.content()));
 * }
 * }</pre>
 * An entry is only valid until the stream advances to the next entry.
 */
@Api.Preview
@Api.Since("28.0.0")
public interface ZipEntryEntity {
    /**
     * Name of the entry.
     *
     * @return entry name
     */
    String name();

    /**
     * Whether this entry is a directory.
     *
     * @return {@code true} for a directory entry
     */
    boolean directory();

    /**
     * Uncompressed size of the entry content.
     * The size may not be known before the content is read, when the archive declares it after the content.
     *
     * @return entry size, or empty if not known
     */
    OptionalLong size();

    /**
     * Uncompressed content of the entry.
     * Closing the returned stream does not close the archive; unread content is skipped.
     *
     * @return input stream to entry bytes
     */
    InputStream content();
}
