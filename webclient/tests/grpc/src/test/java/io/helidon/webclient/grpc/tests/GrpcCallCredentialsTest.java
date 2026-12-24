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

package io.helidon.webclient.grpc.tests;

import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;

import io.helidon.webclient.grpc.GrpcClient;
import io.helidon.webclient.grpc.GrpcClientMethodDescriptor;
import io.helidon.webclient.grpc.GrpcServiceDescriptor;
import io.helidon.webserver.WebServer;
import io.helidon.webserver.grpc.GrpcRouting;
import io.helidon.webserver.testing.junit5.ServerTest;
import io.helidon.webserver.testing.junit5.SetUpRoute;

import io.grpc.CallCredentials;
import io.grpc.Metadata;
import io.grpc.SecurityLevel;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Verifies that {@link CallCredentials} configured on the client reach the server as request metadata.
 */
@ServerTest
class GrpcCallCredentialsTest {

    private static final Metadata.Key<String> AUTHORIZATION =
            Metadata.Key.of("authorization", Metadata.ASCII_STRING_MARSHALLER);
    private static final AtomicReference<String> receivedAuthorization = new AtomicReference<>();

    private final GrpcClient grpcClient;
    private final String authority;

    GrpcCallCredentialsTest(WebServer server) {
        this.authority = "localhost:" + server.port();
        this.grpcClient = GrpcClient.builder()
                .tls(t -> t.enabled(false))
                .baseUri("http://" + authority)
                .build();
    }

    @SetUpRoute
    static void setUpRoute(GrpcRouting.Builder routing) {
        routing.intercept(new ServerInterceptor() {
                    @Override
                    public <ReqT, RespT> ServerCall.Listener<ReqT> interceptCall(ServerCall<ReqT, RespT> call,
                                                                                Metadata headers,
                                                                                ServerCallHandler<ReqT, RespT> next) {
                        receivedAuthorization.set(headers.get(AUTHORIZATION));
                        return next.startCall(call, headers);
                    }
                })
                .unary(Strings.getDescriptor(), "StringService", "Upper", GrpcCallCredentialsTest::upper);
    }

    @BeforeEach
    void reset() {
        receivedAuthorization.set(null);
    }

    @Test
    void serviceCredentialsAreSent() {
        BearerCredentials credentials = new BearerCredentials("service");
        callUpper(GrpcServiceDescriptor.builder()
                      .serviceName("StringService")
                      .callCredentials(credentials)
                      .putMethod("Upper", upperMethod().build())
                      .build());

        assertThat(receivedAuthorization.get(), is("Bearer service"));
        assertThat(credentials.requestInfo.get().getAuthority(), is(authority));
        assertThat(credentials.requestInfo.get().getSecurityLevel(), is(SecurityLevel.NONE));
        assertThat(credentials.requestInfo.get().getMethodDescriptor().getFullMethodName(), is("StringService/Upper"));
    }

    @Test
    void methodCredentialsOverrideServiceCredentials() {
        GrpcClientMethodDescriptor.Builder method = upperMethod();
        method.callCredentials(new BearerCredentials("method"));
        callUpper(GrpcServiceDescriptor.builder()
                      .serviceName("StringService")
                      .callCredentials(new BearerCredentials("service"))
                      .putMethod("Upper", method.build())
                      .build());

        assertThat(receivedAuthorization.get(), is("Bearer method"));
    }

    @Test
    void stubCallCredentialsAreSent() {
        Strings.StringMessage res = StringServiceGrpc.newBlockingStub(grpcClient.channel())
                .withCallCredentials(new BearerCredentials("stub"))
                .upper(Strings.StringMessage.newBuilder().setText("hello").build());

        assertThat(res.getText(), is("HELLO"));
        assertThat(receivedAuthorization.get(), is("Bearer stub"));
    }

    @Test
    void failingCredentialsFailCall() {
        CallCredentials failing = new CallCredentials() {
            @Override
            public void applyRequestMetadata(RequestInfo requestInfo, Executor appExecutor, MetadataApplier applier) {
                applier.fail(Status.UNAUTHENTICATED.withDescription("no token"));
            }
        };
        GrpcServiceDescriptor descriptor = GrpcServiceDescriptor.builder()
                .serviceName("StringService")
                .callCredentials(failing)
                .putMethod("Upper", upperMethod().build())
                .build();

        StatusRuntimeException e = assertThrows(StatusRuntimeException.class, () -> callUpper(descriptor));

        assertThat(e.getStatus().getCode(), is(Status.Code.UNAUTHENTICATED));
        assertThat(e.getStatus().getDescription(), is("no token"));
        assertThat("server must not be called", receivedAuthorization.get(), nullValue());
    }

    private static GrpcClientMethodDescriptor.Builder upperMethod() {
        return GrpcClientMethodDescriptor.unary("StringService", "Upper")
                .requestType(Strings.StringMessage.class)
                .responseType(Strings.StringMessage.class);
    }

    private static void upper(Strings.StringMessage req, StreamObserver<Strings.StringMessage> observer) {
        observer.onNext(Strings.StringMessage.newBuilder()
                                .setText(req.getText().toUpperCase(Locale.ROOT))
                                .build());
        observer.onCompleted();
    }

    private void callUpper(GrpcServiceDescriptor descriptor) {
        Strings.StringMessage res = grpcClient.serviceClient(descriptor)
                .unary("Upper", Strings.StringMessage.newBuilder().setText("hello").build());
        assertThat(res.getText(), is("HELLO"));
    }

    /**
     * Applies a bearer token asynchronously on the application executor, as token-refreshing credentials do.
     */
    private static class BearerCredentials extends CallCredentials {
        private final String token;
        private final AtomicReference<RequestInfo> requestInfo = new AtomicReference<>();

        BearerCredentials(String token) {
            this.token = token;
        }

        @Override
        public void applyRequestMetadata(RequestInfo requestInfo, Executor appExecutor, MetadataApplier applier) {
            this.requestInfo.set(requestInfo);
            appExecutor.execute(() -> {
                Metadata headers = new Metadata();
                headers.put(AUTHORIZATION, "Bearer " + token);
                applier.apply(headers);
            });
        }
    }
}
