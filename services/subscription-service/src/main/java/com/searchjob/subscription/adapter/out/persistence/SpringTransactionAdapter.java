package com.searchjob.subscription.adapter.out.persistence;

import com.searchjob.subscription.application.port.out.TransactionPort;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * Spring {@link PlatformTransactionManager} adapter implementing {@link TransactionPort}.
 */
public class SpringTransactionAdapter implements TransactionPort {

    private final TransactionTemplate requiredTemplate;
    private final TransactionTemplate requiresNewTemplate;
    private final TransactionTemplate readOnlyTemplate;

    public SpringTransactionAdapter(PlatformTransactionManager transactionManager) {
        this.requiredTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTemplate = new TransactionTemplate(transactionManager);
        this.requiresNewTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.readOnlyTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTemplate.setReadOnly(true);
    }

    @Override
    public <T> T inTransaction(Supplier<T> action) {
        return requiredTemplate.execute(status -> action.get());
    }

    @Override
    public <T> T inNewTransaction(Supplier<T> action) {
        return requiresNewTemplate.execute(status -> action.get());
    }

    @Override
    public <T> T inReadOnlyTransaction(Supplier<T> action) {
        return readOnlyTemplate.execute(status -> action.get());
    }
}
