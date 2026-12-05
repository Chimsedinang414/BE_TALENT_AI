package com.searchjob.subscription.domain.model;

import java.util.UUID;

public record HotPostReceipt(
    UUID requestId, UUID companyId, UUID jobId, UUID grantId, String errorCode) {}
