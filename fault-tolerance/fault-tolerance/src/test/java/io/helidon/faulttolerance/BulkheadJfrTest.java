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

package io.helidon.faulttolerance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import jdk.jfr.EventType;
import jdk.jfr.Recording;
import jdk.jfr.SettingDescriptor;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordingFile;
import org.junit.jupiter.api.Test;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasEntry;
import static org.hamcrest.Matchers.instanceOf;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

class BulkheadJfrTest extends BulkheadBaseTest {
    private static final String EVENT_NAME = "io.helidon.BulkheadAdmission";

    @Test
    void testEventDefaults() {
        EventType type = EventType.getEventType(BulkheadAdmissionEvent.class);
        assertThat(type.getName(), is(EVENT_NAME));
        Map<String, String> defaults = type.getSettingDescriptors()
                .stream()
                .collect(Collectors.toMap(SettingDescriptor::getName, SettingDescriptor::getDefaultValue));
        assertThat(defaults, hasEntry("enabled", "false"));
        assertThat(defaults, hasEntry("stackTrace", "true"));
        assertThat(defaults, hasEntry("threshold", "0 ns"));
    }

    @Test
    void testAdmittedAfterWaitAndQueueFull() throws Exception {
        String name = "unit:jfrAdmitted";
        Bulkhead bulkhead = Bulkhead.builder().limit(1).queueLength(1).name(name).build();

        List<RecordedEvent> events = record(() -> {
            Task inProgress = new Task(0);
            CompletableFuture<Integer> inProgressResult = Async.invokeStatic(() -> bulkhead.invoke(inProgress::run));
            awaitStarted(inProgress);

            Task queued = new Task(1);
            CompletableFuture<Integer> queuedResult = Async.invokeStatic(() -> bulkhead.invoke(queued::run));
            assertEventually(() -> bulkhead.stats().waitingQueueSize() == 1, WAIT_TIMEOUT_MILLIS);

            assertThrows(BulkheadException.class, () -> bulkhead.invoke(() -> 2));

            Thread.sleep(50);
            inProgress.unblock();
            inProgressResult.get(WAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            awaitStarted(queued);
            queued.unblock();
            queuedResult.get(WAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        });

        // immediate admission of the first call is not recorded
        assertThat(events.stream().map(e -> e.getString("outcome")).toList(),
                   contains(BulkheadAdmissionEvent.QUEUE_FULL, BulkheadAdmissionEvent.ADMITTED));
        RecordedEvent full = events.get(0);
        assertThat(full.getString("bulkhead"), is(name));
        assertThat(full.getInt("limit"), is(1));
        assertThat(full.getInt("queueLength"), is(1));
        assertThat(full.getLong("concurrentExecutions"), is(1L));
        assertThat(full.getLong("waitingQueueSize"), is(1L));
        assertThat(full.getStackTrace(), notNullValue());
        RecordedEvent admitted = events.get(1);
        assertThat(admitted.getDuration().toMillis() >= 50, is(true));
        assertThat(admitted.getLong("waitingQueueSize"), is(0L));
    }

    @Test
    void testCancelled() throws Exception {
        Bulkhead bulkhead = Bulkhead.builder().limit(1).queueLength(1).build();

        List<RecordedEvent> events = record(() -> {
            Task inProgress = new Task(0);
            CompletableFuture<Integer> inProgressResult = Async.invokeStatic(() -> bulkhead.invoke(inProgress::run));
            awaitStarted(inProgress);

            Supplier<Integer> queuedSupplier = () -> 1;
            CompletableFuture<Integer> queuedResult = Async.invokeStatic(() -> bulkhead.invoke(queuedSupplier));
            assertEventually(() -> bulkhead.stats().waitingQueueSize() == 1, WAIT_TIMEOUT_MILLIS);
            assertThat(bulkhead.cancelSupplier(queuedSupplier), is(true));
            queuedResult.get(WAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);

            inProgress.unblock();
            inProgressResult.get(WAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        });

        assertThat(events.stream().map(e -> e.getString("outcome")).toList(),
                   contains(BulkheadAdmissionEvent.CANCELLED));
    }

    @Test
    void testInterrupted() throws Exception {
        Bulkhead bulkhead = Bulkhead.builder().limit(1).queueLength(1).build();

        List<RecordedEvent> events = record(() -> {
            Task inProgress = new Task(0);
            CompletableFuture<Integer> inProgressResult = Async.invokeStatic(() -> bulkhead.invoke(inProgress::run));
            awaitStarted(inProgress);

            CompletableFuture<Integer> queuedResult = new CompletableFuture<>();
            Thread queuedThread = Thread.ofVirtual().start(() -> {
                try {
                    queuedResult.complete(bulkhead.invoke(() -> 1));
                } catch (Throwable t) {
                    queuedResult.completeExceptionally(t);
                }
            });
            assertEventually(() -> bulkhead.stats().waitingQueueSize() == 1, WAIT_TIMEOUT_MILLIS);
            queuedThread.interrupt();
            ExecutionException e = assertThrows(ExecutionException.class,
                                                () -> queuedResult.get(WAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
            assertThat(e.getCause(), instanceOf(BulkheadException.class));

            inProgress.unblock();
            inProgressResult.get(WAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
        });

        assertThat(events.stream().map(e -> e.getString("outcome")).toList(),
                   contains(BulkheadAdmissionEvent.INTERRUPTED));
    }

    @Test
    void testNotRecordedUnlessEnabled() throws Exception {
        Bulkhead bulkhead = Bulkhead.builder().limit(1).queueLength(0).build();
        Path file = Files.createTempFile("bulkhead", ".jfr");
        try (Recording recording = new Recording()) {
            recording.start();
            Task inProgress = new Task(0);
            CompletableFuture<Integer> inProgressResult = Async.invokeStatic(() -> bulkhead.invoke(inProgress::run));
            awaitStarted(inProgress);
            assertThrows(BulkheadException.class, () -> bulkhead.invoke(() -> 1));
            inProgress.unblock();
            inProgressResult.get(WAIT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS);
            recording.stop();
            recording.dump(file);
            assertThat(admissionEvents(file), is(empty()));
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static List<RecordedEvent> record(ThrowingRunnable scenario) throws Exception {
        Path file = Files.createTempFile("bulkhead", ".jfr");
        try (Recording recording = new Recording()) {
            recording.enable(EVENT_NAME);
            recording.start();
            scenario.run();
            recording.stop();
            recording.dump(file);
            return admissionEvents(file);
        } finally {
            Files.deleteIfExists(file);
        }
    }

    private static List<RecordedEvent> admissionEvents(Path file) throws Exception {
        return RecordingFile.readAllEvents(file)
                .stream()
                .filter(e -> e.getEventType().getName().equals(EVENT_NAME))
                .sorted((a, b) -> a.getEndTime().compareTo(b.getEndTime()))
                .toList();
    }

    private static void awaitStarted(Task task) throws InterruptedException {
        if (!task.waitUntilStarted(WAIT_TIMEOUT_MILLIS)) {
            fail("Task not started");
        }
    }

    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
