package com.searchjob.subscription.application.port.in;

import com.searchjob.subscription.domain.model.PlanSummary;

import java.util.List;
import java.util.UUID;

/**
 * Inbound port: plan-related use cases.
 */
public interface PlanUseCase {

    /** Returns all purchasable (active) plans with their features. */
    List<PlanSummary> getAllActivePlans();

    /** Returns one plan by its code (FREE, BASIC, PRO...). Throws PlanNotFoundException if absent. */
    PlanSummary getPlanByCode(String code);
}
