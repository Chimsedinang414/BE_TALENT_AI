package com.searchjob.payment.application.port.out;

import com.searchjob.payment.entity.Transaction;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TransactionPersistencePort {
    Optional<Transaction> findByProviderAndProviderTxnId(String provider, String providerTxnId);
    Transaction saveTransaction(Transaction transaction);
    List<Transaction> findByOrderIdOrderByCreatedAtDesc(UUID orderId);
}
