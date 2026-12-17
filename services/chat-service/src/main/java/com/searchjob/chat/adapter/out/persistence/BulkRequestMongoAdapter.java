package com.searchjob.chat.adapter.out.persistence;

import com.searchjob.chat.domain.exception.ChatDomainException;
import com.searchjob.chat.domain.exception.ChatErrorCode;
import com.searchjob.chat.domain.port.in.BulkMessageUseCase.Result;
import com.searchjob.chat.domain.port.out.BulkRequestPort;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;

@Repository
public class BulkRequestMongoAdapter implements BulkRequestPort {
    private final MongoTemplate mongo;
    private final TransactionTemplate transaction;

    public BulkRequestMongoAdapter(MongoTemplate mongo) {
        this.mongo = mongo;
        this.transaction = new TransactionTemplate(new MongoTransactionManager(mongo.getMongoDatabaseFactory()));
    }

    // Only store the request digest and delivery receipts. Never save a bearer token or a second copy of the text.
    @Document("chat_bulk_requests")
    record Batch(@Id String id, String fingerprint, String owner, Instant leaseUntil, Instant expireAt, Result result) {}

    @Override
    public Optional<Result> replay(String key, String fingerprint, Instant now) {
        Batch batch = mongo.findById(key, Batch.class);
        if (batch == null) return Optional.empty();
        if (!batch.fingerprint().equals(fingerprint)) {
            throw new ChatDomainException(ChatErrorCode.BULK_REQUEST_CONFLICT,
                    "Mã yêu cầu đã được dùng cho nội dung hoặc danh sách khác");
        }
        if (batch.result() != null) return Optional.of(batch.result());
        if (batch.leaseUntil().isAfter(now)) throw new ChatDomainException(ChatErrorCode.BULK_REQUEST_IN_PROGRESS,
                "Yêu cầu đang được xử lý. Vui lòng thử lại với cùng mã yêu cầu");
        return Optional.empty();
    }

    protected void requireTransactions() {
        var hello = mongo.executeCommand(new org.bson.Document("hello", 1));
        if (!hello.containsKey("setName") && !"isdbgrid".equals(hello.getString("msg"))) {
            throw new ChatDomainException(ChatErrorCode.UPSTREAM_UNAVAILABLE,
                    "Gửi hàng loạt yêu cầu MongoDB hỗ trợ giao dịch");
        }
    }

    @Override
    public boolean claim(String key, String fingerprint, String owner, Instant now) {
        requireTransactions();
        Instant until = now.plus(Duration.ofMinutes(5));
        try {
            mongo.insert(new Batch(key, fingerprint, owner, until, now.plus(Duration.ofDays(7)), null));
            return true;
        } catch (DuplicateKeyException existing) {
            // A crashed worker can be replaced after its lease. Completed results are immutable.
            Query stale = Query.query(Criteria.where("_id").is(key).and("fingerprint").is(fingerprint)
                    .and("leaseUntil").lte(now).and("result").is(null));
            return mongo.updateFirst(stale, new Update().set("owner", owner).set("leaseUntil", until),
                    Batch.class).getModifiedCount() == 1;
        }
    }

    @Override
    public void complete(String key, String owner, Result result) {
        Query mine = Query.query(Criteria.where("_id").is(key).and("owner").is(owner).and("result").is(null));
        if (mongo.updateFirst(mine, new Update().set("result", result), Batch.class).getMatchedCount() != 1) {
            throw new ChatDomainException(ChatErrorCode.BULK_REQUEST_IN_PROGRESS, "Vui lòng kiểm tra lại kết quả gửi");
        }
    }

    @Override
    public <T> T inTransaction(Supplier<T> work) {
        return transaction.execute(status -> work.get());
    }
}
