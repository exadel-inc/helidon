/*
 * Copyright (c) 2023, 2026 Oracle and/or its affiliates.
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

package io.helidon.webclient.http1;

import io.helidon.builder.api.Option;
import io.helidon.builder.api.Prototype;
import io.helidon.common.Api;
import io.helidon.http.HttpConfig;
import io.helidon.webclient.spi.ProtocolConfig;

/**
 * Configuration of an HTTP/1.1 client.
 */
@Api.Stable
@Prototype.Blueprint(decorator = Http1ClientConfigSupport.ProtocolConfigDecorator.class)
@Prototype.Configured
@Prototype.IncludeDefaultMethods("maxBufferedEntitySize")
interface Http1ClientProtocolConfigBlueprint extends ProtocolConfig, HttpConfig {
    @Override
    default String type() {
        return Http1ProtocolProvider.CONFIG_KEY;
    }

    /**
     * Name of this protocol configuration.
     *
     * @return protocol configuration name
     */
    @Option.Configured
    @Option.Default(Http1ProtocolProvider.CONFIG_KEY)
    @Override
    String name();

    /**
     * Whether to use keep alive by default.
     *
     * @return {@code true} for keeping connections alive and re-using them for multiple requests (default), {@code false}
     *  to create a new connection for each request
     */
    @Option.Configured
    @Option.DefaultBoolean(true)
    boolean defaultKeepAlive();

    /**
     * Whether to actively monitor idle cached connections to detect connections closed by the server.
     * <p>
     * When enabled (default), each idle connection in the connection cache uses a virtual thread that periodically
     * reads from the socket, so connections severed while idle are discarded before they are reused.
     * Disabling this removes the monitoring overhead (noticeable with large connection pools), at the cost
     * of a request failing if it is sent over a connection that was closed while idle.
     *
     * @return {@code true} to monitor idle cached connections (default), {@code false} to disable monitoring
     */
    @Option.Configured
    @Option.DefaultBoolean(true)
    boolean idleConnectionMonitoring();

    /**
     * Configure the maximum allowed headers size of the response, which must be greater than {@code 0}.
     * <p>
     * If both {@code max-header-size} and {@code max-headers-size} are configured, the deprecated
     * {@code max-header-size} key takes precedence for backward compatibility.
     *
     * @return maximum headers size
     * @deprecated use {@link #maxHeadersSize()} instead
     */
    @Deprecated(since = "27.0.0")
    @Option.Deprecated("maxHeadersSize")
    @Option.Decorator(Http1ClientConfigSupport.MaxHeaderSizeDecorator.class)
    @Option.Configured
    @Option.DefaultInt(16384)
    int maxHeaderSize();

    /**
     * Configure the maximum allowed length of the status line from the response.
     *
     * @return maximum status line length
     */
    @Option.Configured
    @Option.DefaultInt(256)
    int maxStatusLineLength();
}
