package com.searchjob.auth.application.service;

import com.searchjob.auth.application.port.out.TransactionPort;

import java.util.function.Supplier;

/** Package-private helper running actions within {@link TransactionPort} when wired, or directly in pure unit tests. */
final class TransactionSupport {

    private TransactionSupport() {
    }

    static <T> T inTransaction(TransactionPort txPort, Supplier<T> action) {
        return txPort != null ? txPort.inTransaction(action) : action.get();
    }

    static <T> T inReadOnlyTransaction(TransactionPort txPort, Supplier<T> action) {
        return txPort != null ? txPort.inReadOnlyTransaction(action) : action.get();
    }

    static void runInTransaction(TransactionPort txPort, Runnable action) {
        if (txPort != null) {
            txPort.runInTransaction(action);
        } else {
            action.run();
        }
    }

    static void runInReadOnlyTransaction(TransactionPort txPort, Runnable action) {
        if (txPort != null) {
            txPort.runInReadOnlyTransaction(action);
        } else {
            action.run();
        }
    }
}
