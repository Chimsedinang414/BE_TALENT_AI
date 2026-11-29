package com.searchjob.jobpostingservice.infrastructure.cache;

import com.searchjob.jobpostingservice.application.port.CacheInvalidationPort;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
public class SpringCacheInvalidationAdapter implements CacheInvalidationPort {
    private final CacheManager caches;
    public SpringCacheInvalidationAdapter(CacheManager caches) { this.caches = caches; }
    public void invalidateAfterCommit(String... names) {
        Runnable clear = () -> {
            for (String name : names) {
                var cache = caches.getCache(name);
                if (cache != null) cache.clear();
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override public void afterCommit() { clear.run(); }
            });
        } else clear.run();
    }
}
