package com.searchjob.payment.application.port.out;

import com.searchjob.payment.domain.model.Transaction;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound persistence port for payment provider transactions. */
public interface TransactionPersistencePort {

    Optional<Transaction> findByProviderAndProviderTxnId(String provider, String providerTxnId);

    Transaction saveTransaction(Transaction transaction);

    List<Transaction> findByOrderIdOrderByCreatedAtDesc(UUID orderId);
}
