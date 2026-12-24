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

package io.helidon.webclient.tracing;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import io.helidon.common.Api;
import io.helidon.common.LazyValue;
import io.helidon.common.context.Context;
import io.helidon.http.ClientRequestHeaders;
import io.helidon.http.Header;
import io.helidon.http.HeaderName;
import io.helidon.http.HeaderNames;
import io.helidon.http.HeaderValues;
import io.helidon.http.Status;
import io.helidon.service.registry.Services;
import io.helidon.tracing.HeaderConsumer;
import io.helidon.tracing.HeaderProvider;
import io.helidon.tracing.Span;
import io.helidon.tracing.SpanContext;
import io.helidon.tracing.Tag;
import io.helidon.tracing.Tracer;
import io.helidon.tracing.config.SpanTracingConfig;
import io.helidon.tracing.config.TracingConfig;
import io.helidon.webclient.api.ClientUri;
import io.helidon.webclient.api.WebClientServiceRequest;
import io.helidon.webclient.api.WebClientServiceResponse;
import io.helidon.webclient.spi.WebClientService;

/**
 * Client service for tracing propagation.
 * This service adds appropriate headers to the outbound request to propagate trace across services, so the spans
 * can form a hierarchy in a tracer, such as Jaeger.
 * <p>
 * When created from configuration, tracing can be configured for specific outbound targets using the {@code targets}
 * list; each target may define {@code host}, {@code path} and {@code methods} to match, and tracing configuration
 * (such as {@code enabled} and {@code components}) used for matching requests. The client span is component
 * {@code web-client}, span {@code HTTP Request}. Matched configuration is also used by other client services
 * of the request, such as the {@code security:outbound} span of component {@code security}.
 */
@Api.Stable
public class WebClientTracing implements WebClientService {
    private static final String COMPONENT = "web-client";
    private static final String SPAN_NAME = "HTTP Request";

    private final LazyValue<Tracer> applicationTracer;
    private final Function<Context, Tracer> tracerFunction;
    private final List<OutboundTargetTracingConfig> targets;

    private WebClientTracing() {
        this(() -> Services.get(Tracer.class), List.of());
    }

    private WebClientTracing(Supplier<Tracer> tracer, List<OutboundTargetTracingConfig> targets) {
        this.applicationTracer = LazyValue.create(tracer);
        this.tracerFunction = ctx -> ctx.get(Tracer.class)
                .orElseGet(applicationTracer);
        this.targets = targets;
    }

    private WebClientTracing(Tracer tracer) {
        this.applicationTracer = LazyValue.create(tracer);
        this.tracerFunction = ctx -> tracer;
        this.targets = List.of();
    }

    /**
     * Creates new instance of client tracing service.
     *
     * @return client tracing service
     */
    public static WebClientService create() {
        return new WebClientTracing();
    }

    /**
     * Creates a new client tracing service for a specific tracer.
     *
     * @param tracer to create new spans
     * @return client tracing service
     */
    public static WebClientService create(Tracer tracer) {
        return new WebClientTracing(tracer);
    }

    static WebClientService create(Supplier<Tracer> tracer, List<OutboundTargetTracingConfig> targets) {
        return new WebClientTracing(tracer, targets);
    }

    @Override
    public String type() {
        return "tracing";
    }

    @Override
    public WebClientServiceResponse handle(Chain chain, WebClientServiceRequest request) {
        Context context = request.context();
        TracingConfig targetConfig = null;
        for (OutboundTargetTracingConfig target : targets) {
            if (target.matches(request.method(), request.uri())) {
                targetConfig = targetConfig == null
                        ? target.tracingConfig()
                        : TracingConfig.merge(targetConfig, target.tracingConfig());
            }
        }
        if (targetConfig == null) {
            return handle(chain, request, SpanTracingConfig.ENABLED);
        }

        // target specific configuration is visible to other client services (such as security) only for this request
        Optional<TracingConfig> previous = context.get(TracingConfig.class);
        TracingConfig resolved = previous.isPresent() ? TracingConfig.merge(previous.get(), targetConfig) : targetConfig;
        context.register(resolved);
        try {
            return handle(chain, request, resolved.spanConfig(COMPONENT, SPAN_NAME));
        } finally {
            context.register(previous.orElse(TracingConfig.ENABLED));
        }
    }

    private WebClientServiceResponse handle(Chain chain, WebClientServiceRequest request, SpanTracingConfig spanConfig) {
        if (!spanConfig.enabled()) {
            return chain.proceed(request);
        }
        String method = request.method().text();

        Tracer tracer = tracerFunction.apply(request.context());

        ClientUri uriInfo = request.uri();
        String url = uriInfo.scheme() + "://" + uriInfo.authority() + uriInfo.path().path();
        Span.Builder spanBuilder = tracer.spanBuilder(spanConfig.newName().orElse(method + "-" + url));

        request.context().get(SpanContext.class).ifPresent(spanBuilder::parent);

        spanBuilder.kind(Span.Kind.CLIENT);
        spanBuilder.tag(Tag.COMPONENT.create("helidon-webclient"));
        spanBuilder.tag(Tag.HTTP_METHOD.create(method));
        spanBuilder.tag(Tag.HTTP_URL.create(url));
        Span span = spanBuilder.start();

        request.context().register(span.context());

        tracer.inject(span.context(),
                      HeaderProvider.empty(),
                      new ClientHeaderConsumer(request.headers()));

        try {
            WebClientServiceResponse response = chain.proceed(request);
            Status status = response.status();
            span.tag(Tag.HTTP_STATUS.create(status.code()));

            Status.Family family = status.family();

            if (status.code() >= 400) {
                String errorKind = family == Status.Family.CLIENT_ERROR ? "ClientError" : "ServerError";
                span.addEvent("error", Map.of("message", "Response HTTP status: " + status,
                                              "error.kind", errorKind));

            }

            span.end();

            return response;
        } catch (Throwable e) {
            span.end(e);
            throw e;
        }
    }

    private static class ClientHeaderConsumer implements HeaderConsumer {
        private final ClientRequestHeaders headers;

        private ClientHeaderConsumer(ClientRequestHeaders headers) {
            this.headers = headers;
        }

        @Override
        public void setIfAbsent(String key, String... values) {
            HeaderName name = HeaderNames.create(key);
            if (!headers.contains(name)) {
                headers.set(name, values);
            }
        }

        @Override
        public void set(String key, String... values) {
            headers.set(HeaderValues.create(key, values));
        }

        @Override
        public Iterable<String> keys() {
            return headers.stream()
                    .map(Header::name)
                    .toList();
        }

        @Override
        public Optional<String> get(String key) {
            return headers.first(HeaderNames.create(key));
        }

        @Override
        public Iterable<String> getAll(String key) {
            return headers.all(HeaderNames.create(key), List::of);
        }

        @Override
        public boolean contains(String key) {
            return headers.contains(HeaderNames.create(key));
        }
    }
}
