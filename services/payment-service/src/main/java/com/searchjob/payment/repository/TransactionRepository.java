package com.searchjob.payment.repository;

import com.searchjob.payment.entity.Transaction;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface TransactionRepository extends JpaRepository<Transaction, UUID>, TransactionPersistencePort {

    @Override
    default Transaction saveTransaction(Transaction transaction) { return save(transaction); }

    Optional<Transaction> findByProviderAndProviderTxnId(String provider, String providerTxnId);

    List<Transaction> findByOrderIdOrderByCreatedAtDesc(UUID orderId);
}

