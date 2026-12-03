package com.searchjob.subscription.application.port.out;

import java.util.function.Supplier;

/**
 * Outbound port abstracting transactional boundaries so application use cases stay
 * independent of Spring transaction annotations and proxies.
 */
public interface TransactionPort {

    <T> T inTransaction(Supplier<T> action);

    default void inTransaction(Runnable action) {
        inTransaction(() -> {
            action.run();
            return null;
        });
    }

    default <T> T inNewTransaction(Supplier<T> action) {
        return inTransaction(action);
    }

    default <T> T inReadOnlyTransaction(Supplier<T> action) {
        return inTransaction(action);
    }

    static TransactionPort direct() {
        return new TransactionPort() {
            @Override
            public <T> T inTransaction(Supplier<T> action) {
                return action.get();
            }
        };
    }
}
