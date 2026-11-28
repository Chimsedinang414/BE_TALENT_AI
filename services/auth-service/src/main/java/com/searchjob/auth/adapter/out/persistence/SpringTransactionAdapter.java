package com.searchjob.auth.adapter.out.persistence;

import com.searchjob.auth.application.port.out.TransactionPort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/** Spring-managed transaction boundary adapter implementing {@link TransactionPort}. */
@Component
public class SpringTransactionAdapter implements TransactionPort {

    private final TransactionTemplate writeTemplate;
    private final TransactionTemplate readOnlyTemplate;

    public SpringTransactionAdapter(PlatformTransactionManager transactionManager) {
        this.writeTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTemplate.setReadOnly(true);
    }

    @Override
    public <T> T inTransaction(Supplier<T> action) {
        return writeTemplate.execute(status -> action.get());
    }

    @Override
    public <T> T inReadOnlyTransaction(Supplier<T> action) {
        return readOnlyTemplate.execute(status -> action.get());
    }
}
