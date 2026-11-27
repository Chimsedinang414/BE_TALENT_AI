package com.searchjob.application.adapter.out.persistence;

import com.searchjob.application.application.port.out.UnitOfWork;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.*;
import java.util.function.Supplier;

@Component
public class SpringUnitOfWork implements UnitOfWork {
    private final TransactionTemplate transactions;
    public SpringUnitOfWork(PlatformTransactionManager manager) { transactions = new TransactionTemplate(manager); }
    public <T> T execute(Supplier<T> operation) { return transactions.execute(tx -> operation.get()); }
    public void afterCompletion(Runnable rollback, Runnable unknown) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCompletion(int completion) {
                if (completion == STATUS_ROLLED_BACK) rollback.run();
                else if (completion == STATUS_UNKNOWN) unknown.run();
            }
        });
    }
}
