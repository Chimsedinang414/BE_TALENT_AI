package com.searchjob.notification.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** Separate Spring bean invoking asynchronous email delivery without self-invocation proxy bypass. */
@Component
public class EmailDeliveryAsyncDispatcher {

    private static final Logger log = LoggerFactory.getLogger(EmailDeliveryAsyncDispatcher.class);

    @Async
    public void dispatchAsync(Runnable task) {
        try {
            task.run();
        } catch (Exception ex) {
            log.error("[EmailAsync] Uncaught exception during async email dispatch: {}", ex.getMessage(), ex);
        }
    }
}
