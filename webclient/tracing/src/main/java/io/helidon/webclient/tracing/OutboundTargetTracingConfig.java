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

package io.helidon.webclient.tracing;

import java.util.List;
import java.util.Optional;

import io.helidon.config.Config;
import io.helidon.http.Method;
import io.helidon.http.MethodPredicate;
import io.helidon.http.PathMatcher;
import io.helidon.http.PathMatchers;
import io.helidon.tracing.config.TracingConfig;
import io.helidon.webclient.api.ClientUri;

/**
 * Tracing configuration for outbound requests to a specific target (host, path and methods).
 * Each of {@code host}, {@code path} and {@code methods} is optional; a missing one matches any value.
 */
record OutboundTargetTracingConfig(Optional<String> host,
                                   PathMatcher pathMatcher,
                                   MethodPredicate methodPredicate,
                                   TracingConfig tracingConfig) {

    static OutboundTargetTracingConfig create(Config config) {
        List<Method> methods = config.get("methods")
                .asList(String.class)
                .orElseGet(List::of)
                .stream()
                .map(Method::create)
                .toList();
        return new OutboundTargetTracingConfig(config.get("host").asString().asOptional(),
                                               config.get("path").asString()
                                                       .map(PathMatchers::create)
                                                       .orElseGet(PathMatchers::any),
                                               Method.predicate(methods),
                                               TracingConfig.create(config));
    }

    boolean matches(Method method, ClientUri uri) {
        return host.map(it -> it.equalsIgnoreCase(uri.host())).orElse(true)
                && methodPredicate.test(method)
                && pathMatcher.match(uri.path()).accepted();
    }
}
