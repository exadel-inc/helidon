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

package io.helidon.security.integration.common;

import java.util.Optional;

import io.helidon.common.context.Context;
import io.helidon.common.context.Contexts;
import io.helidon.tracing.Span;
import io.helidon.tracing.SpanContext;
import io.helidon.tracing.Tracer;
import io.helidon.tracing.config.ComponentTracingConfig;
import io.helidon.tracing.config.SpanTracingConfig;
import io.helidon.tracing.config.TracingConfig;

import org.junit.jupiter.api.Test;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SecurityTracingTest {
    @Test
    void outboundSpanCheckForParent() {
        Tracer tracer = mock(Tracer.class);
        Span.Builder<?> spanBuilder = mock(Span.Builder.class, RETURNS_SELF);
        Span span = mock(Span.class);
        when(spanBuilder.start()).thenReturn(span);
        when(span.context()).thenReturn(mock(SpanContext.class));
        when(tracer.spanBuilder(anyString())).thenAnswer(invocation -> spanBuilder);

        TracingConfig tracingConfig = TracingConfig.builder()
                .addComponent(ComponentTracingConfig.builder("security")
                                      .addSpan(SpanTracingConfig.builder("security").enabled(false).build())
                                      .addSpan(SpanTracingConfig.builder("security:outbound")
                                                       .checkForParent(true)
                                                       .build())
                                      .build())
                .build();

        Context withoutParent = Context.create();
        withoutParent.register(tracer);
        withoutParent.register(tracingConfig);
        Optional<Span> outbound = Contexts.runInContext(withoutParent,
                                                        () -> SecurityTracing.get(withoutParent).outboundTracing().span());
        assertThat("Outbound span without parent", outbound.isPresent(), is(false));

        Context withParent = Context.create();
        withParent.register(tracer);
        withParent.register(tracingConfig);
        withParent.register(mock(SpanContext.class));
        outbound = Contexts.runInContext(withParent,
                                         () -> SecurityTracing.get(withParent).outboundTracing().span());
        assertThat("Outbound span with parent", outbound.isPresent(), is(true));
    }
}
