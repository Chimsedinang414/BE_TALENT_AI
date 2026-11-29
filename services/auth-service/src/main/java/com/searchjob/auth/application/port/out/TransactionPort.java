package com.searchjob.auth.application.port.out;

import java.util.function.Supplier;

/** Outbound port defining declarative transaction boundaries without coupling application services to Spring. */
public interface TransactionPort {

    <T> T inTransaction(Supplier<T> action);

    <T> T inReadOnlyTransaction(Supplier<T> action);

    default void runInTransaction(Runnable action) {
        inTransaction(() -> {
            action.run();
            return null;
        });
    }

    default void runInReadOnlyTransaction(Runnable action) {
        inReadOnlyTransaction(() -> {
            action.run();
            return null;
        });
    }
}
