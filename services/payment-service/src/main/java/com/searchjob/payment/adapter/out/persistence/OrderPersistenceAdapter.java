package com.searchjob.payment.adapter.out.persistence;

import com.searchjob.payment.adapter.out.persistence.entity.OrderJpaEntity;
import com.searchjob.payment.adapter.out.persistence.mapper.PaymentPersistenceMapper;
import com.searchjob.payment.adapter.out.persistence.repository.OrderJpaRepository;
import com.searchjob.payment.application.port.out.OrderPersistencePort;
import com.searchjob.payment.domain.model.Order;
import com.searchjob.payment.domain.model.OrderStatus;
import com.searchjob.payment.domain.model.PageQuery;
import com.searchjob.payment.domain.model.PagedResult;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Outbound persistence adapter bridging {@link OrderPersistencePort} to Spring Data JPA. */
@Component
public class OrderPersistenceAdapter implements OrderPersistencePort {

    private final OrderJpaRepository jpaRepository;
    private final PaymentPersistenceMapper mapper;

    public OrderPersistenceAdapter(OrderJpaRepository jpaRepository, PaymentPersistenceMapper mapper) {
        this.jpaRepository = jpaRepository;
        this.mapper = mapper;
    }

    @Override
    public Optional<Order> findByOrderCode(Long orderCode) {
        return jpaRepository.findByOrderCode(orderCode).map(mapper::toDomain);
    }

    @Override
    public Optional<Order> findByOrderCodeWithLock(Long orderCode) {
        return jpaRepository.findByOrderCodeWithLock(orderCode).map(mapper::toDomain);
    }

    @Override
    public Optional<Order> findByIdWithLock(UUID id) {
        return jpaRepository.findByIdWithLock(id).map(mapper::toDomain);
    }

    @Override
    public Optional<Order> findOrderById(UUID id) {
        return jpaRepository.findById(id).map(mapper::toDomain);
    }

    @Override
    public Order saveOrder(Order order) {
        OrderJpaEntity saved = jpaRepository.save(mapper.toEntity(order));
        return mapper.toDomain(saved);
    }

    @Override
    public List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId) {
        return jpaRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public PagedResult<Order> findByUserIdOrderByCreatedAtDesc(UUID userId, PageQuery pageQuery) {
        Page<OrderJpaEntity> page = jpaRepository.findByUserIdOrderByCreatedAtDesc(
                userId, PageRequest.of(pageQuery.page(), pageQuery.size()));
        return mapper.toPagedResult(page, mapper::toDomain);
    }

    @Override
    public PagedResult<Order> findByUserIdAndStatusOrderByCreatedAtDesc(UUID userId, OrderStatus status, PageQuery pageQuery) {
        Page<OrderJpaEntity> page = jpaRepository.findByUserIdAndStatusOrderByCreatedAtDesc(
                userId, status, PageRequest.of(pageQuery.page(), pageQuery.size()));
        return mapper.toPagedResult(page, mapper::toDomain);
    }

    @Override
    public List<Order> findExpiredOrders(OrderStatus status, Instant now) {
        return jpaRepository.findExpiredOrders(status, now, PageRequest.of(0, 50)).stream()
                .map(mapper::toDomain)
                .toList();
    }

    @Override
    public PagedResult<Order> findAllOrders(OrderStatus status, UUID userId, String paymentProvider, PageQuery pageQuery) {
        Page<OrderJpaEntity> page = jpaRepository.findAdminOrdersQuery(
                status, userId, paymentProvider, PageRequest.of(pageQuery.page(), pageQuery.size()));
        return mapper.toPagedResult(page, mapper::toDomain);
    }

    @Override
    public long countOrders() {
        return jpaRepository.count();
    }

    @Override
    public long countOrdersByStatus(OrderStatus status) {
        return jpaRepository.countOrdersByStatus(status);
    }

    @Override
    public BigDecimal sumAmountByStatus(OrderStatus status) {
        return jpaRepository.sumAmountByStatus(status);
    }

    @Override
    public Map<String, BigDecimal> sumRevenueByProvider() {
        Map<String, BigDecimal> result = new HashMap<>();
        List<Object[]> rows = jpaRepository.sumRevenueByProvider();
        if (rows != null) {
            for (Object[] row : rows) {
                if (row.length >= 2 && row[0] != null) {
                    result.put(row[0].toString(), (BigDecimal) row[1]);
                }
            }
        }
        return result;
    }
}
