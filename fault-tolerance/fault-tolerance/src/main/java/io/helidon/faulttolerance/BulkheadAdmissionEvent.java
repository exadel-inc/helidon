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

import jdk.jfr.Category;
import jdk.jfr.Description;
import jdk.jfr.Enabled;
import jdk.jfr.Event;
import jdk.jfr.Label;
import jdk.jfr.Name;
import jdk.jfr.StackTrace;

/**
 * JFR event recorded when a bulkhead call could not be admitted immediately.
 * The event duration is the time spent waiting for the bulkhead; immediate admissions are not recorded.
 */
@Name("io.helidon.BulkheadAdmission")
@Label("Bulkhead Admission")
@Category({"Helidon", "Fault Tolerance"})
@Description("Time spent waiting for a bulkhead and the outcome of the admission attempt")
@Enabled(false)
@StackTrace(true)
class BulkheadAdmissionEvent extends Event {
    static final String ADMITTED = "admitted";
    static final String QUEUE_FULL = "queue-full";
    static final String INTERRUPTED = "interrupted";
    static final String CANCELLED = "cancelled";

    @Label("Bulkhead")
    private String bulkhead;

    @Label("Outcome")
    @Description("One of admitted, queue-full, interrupted or cancelled")
    private String outcome;

    @Label("Limit")
    @Description("Maximal number of parallel executions")
    private int limit;

    @Label("Queue Length")
    @Description("Maximal number of calls waiting in the queue")
    private int queueLength;

    @Label("Concurrent Executions")
    @Description("Number of executions in progress when the event ended")
    private long concurrentExecutions;

    @Label("Waiting Queue Size")
    @Description("Number of calls waiting in the queue when the event ended")
    private long waitingQueueSize;

    void commit(String bulkhead,
                String outcome,
                int limit,
                int queueLength,
                long concurrentExecutions,
                long waitingQueueSize) {
        this.bulkhead = bulkhead;
        this.outcome = outcome;
        this.limit = limit;
        this.queueLength = queueLength;
        this.concurrentExecutions = concurrentExecutions;
        this.waitingQueueSize = waitingQueueSize;
        commit();
    }
}
