package com.searchjob.company.adapter.out.transaction;

import com.searchjob.company.application.port.out.Transactions;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

@Component
public class SpringTransactions implements Transactions {
    private final TransactionTemplate transactions;
    public SpringTransactions(PlatformTransactionManager manager) {
        transactions = new TransactionTemplate(manager);
        transactions.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }
    @Override
    public <T> T requiresNew(Supplier<T> work) {
        return transactions.execute(status -> work.get());
    }
}
