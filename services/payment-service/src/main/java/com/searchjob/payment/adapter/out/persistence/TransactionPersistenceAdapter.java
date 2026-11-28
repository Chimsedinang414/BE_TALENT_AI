package com.searchjob.payment.adapter.out.persistence;

import com.searchjob.payment.adapter.out.persistence.entity.OrderJpaEntity;
import com.searchjob.payment.adapter.out.persistence.entity.TransactionJpaEntity;
import com.searchjob.payment.adapter.out.persistence.mapper.PaymentPersistenceMapper;
import com.searchjob.payment.adapter.out.persistence.repository.OrderJpaRepository;
import com.searchjob.payment.adapter.out.persistence.repository.TransactionJpaRepository;
import com.searchjob.payment.application.port.out.TransactionPersistencePort;
import com.searchjob.payment.domain.model.Transaction;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound persistence adapter bridging {@link TransactionPersistencePort} to Spring Data JPA. */
@Component
public class TransactionPersistenceAdapter implements TransactionPersistencePort {

    private final TransactionJpaRepository jpaRepository;
    private final OrderJpaRepository orderJpaRepository;
    private final PaymentPersistenceMapper mapper;

    public TransactionPersistenceAdapter(TransactionJpaRepository jpaRepository,
                                         OrderJpaRepository orderJpaRepository,
                                         PaymentPersistenceMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.orderJpaRepository = orderJpaRepository;
        this.mapper = mapper;
    }

    @Override
    public Optional<Transaction> findByProviderAndProviderTxnId(String provider, String providerTxnId) {
        return jpaRepository.findByProviderAndProviderTxnId(provider, providerTxnId)
                .map(mapper::toDomain);
    }

    @Override
    public Transaction saveTransaction(Transaction transaction) {
        OrderJpaEntity orderRef = transaction.getOrderId() != null
                ? orderJpaRepository.getReferenceById(transaction.getOrderId())
                : null;
        TransactionJpaEntity saved = jpaRepository.save(mapper.toEntity(transaction, orderRef));
        Transaction domain = mapper.toDomain(saved);
        if (domain.getOrderId() == null) {
            domain.setOrderId(transaction.getOrderId());
        }
        return domain;
    }

    @Override
    public List<Transaction> findByOrderIdOrderByCreatedAtDesc(UUID orderId) {
        return jpaRepository.findByOrderIdOrderByCreatedAtDesc(orderId).stream()
                .map(mapper::toDomain)
                .toList();
    }
}
