package com.searchjob.subscription.application.port.in;

import com.searchjob.subscription.domain.model.HotPostRequest;
import java.util.UUID;

public interface CompanyHotPostUseCase {
  void requestHotPost(HotPostRequest request);

  void releaseUnappliedGrant(UUID grantId);

  void refundOrder(UUID orderId);
}
