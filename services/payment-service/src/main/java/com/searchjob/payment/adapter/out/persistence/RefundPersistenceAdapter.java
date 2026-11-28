package com.searchjob.payment.adapter.out.persistence;

import com.searchjob.payment.adapter.out.persistence.entity.OrderJpaEntity;
import com.searchjob.payment.adapter.out.persistence.entity.RefundJpaEntity;
import com.searchjob.payment.adapter.out.persistence.entity.TransactionJpaEntity;
import com.searchjob.payment.adapter.out.persistence.mapper.PaymentPersistenceMapper;
import com.searchjob.payment.adapter.out.persistence.repository.OrderJpaRepository;
import com.searchjob.payment.adapter.out.persistence.repository.RefundJpaRepository;
import com.searchjob.payment.adapter.out.persistence.repository.TransactionJpaRepository;
import com.searchjob.payment.application.port.out.RefundPersistencePort;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import com.searchjob.payment.domain.model.Refund;
import com.searchjob.payment.domain.model.RefundSource;
import com.searchjob.payment.domain.model.RefundStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Outbound persistence adapter bridging {@link RefundPersistencePort} to Spring Data JPA. */
@Component
public class RefundPersistenceAdapter implements RefundPersistencePort {

    private final RefundJpaRepository jpaRepository;
    private final OrderJpaRepository orderJpaRepository;
    private final TransactionJpaRepository transactionJpaRepository;
    private final PaymentPersistenceMapper mapper;

    public RefundPersistenceAdapter(RefundJpaRepository jpaRepository,
                                    OrderJpaRepository orderJpaRepository,
                                    TransactionJpaRepository transactionJpaRepository,
                                    PaymentPersistenceMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.orderJpaRepository = orderJpaRepository;
        this.transactionJpaRepository = transactionJpaRepository;
        this.mapper = mapper;
    }

    @Override
    public Refund saveRefund(Refund refund) {
        OrderJpaEntity orderRef = refund.getOrderId() != null
                ? orderJpaRepository.getReferenceById(refund.getOrderId())
                : null;
        TransactionJpaEntity txnRef = refund.getTransactionId() != null
                ? transactionJpaRepository.getReferenceById(refund.getTransactionId())
                : null;
        RefundJpaEntity saved = jpaRepository.save(mapper.toEntity(refund, orderRef, txnRef));
        Refund result = mapper.toDomain(saved);
        if (result.getOrderId() == null) {
            result.setOrderId(refund.getOrderId());
        }
        if (result.getOrderCode() == null) {
            result.setOrderCode(refund.getOrderCode());
        }
        if (result.getTransactionId() == null) {
            result.setTransactionId(refund.getTransactionId());
        }
        return result;
    }

    @Override
    public Optional<Refund> findRefundById(UUID id) {
        return jpaRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public List<Refund> findRefundsByOrderId(UUID orderId) {
        return jpaRepository.findByOrderIdOrderByCreatedAtDesc(orderId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public Optional<Refund> findLatestRefundByOrderId(UUID orderId) {
        return jpaRepository.findFirstByOrderIdOrderByCreatedAtDesc(orderId).map(mapper::toDomain);
    }

    @Override
    public boolean existsRefundByOrderIdAndSource(UUID orderId, RefundSource source) {
        return jpaRepository.existsByOrderIdAndSource(orderId, source);
    }

    @Override
    public PagedResult<Refund> findAllRefunds(RefundStatus status, PageQuery pageQuery) {
        Page<RefundJpaEntity> page = jpaRepository.findAllByOptionalStatus(
                status, PageRequest.of(pageQuery.page(), pageQuery.size()));
        return mapper.toPagedResult(page, mapper::toDomain);
    }
}
