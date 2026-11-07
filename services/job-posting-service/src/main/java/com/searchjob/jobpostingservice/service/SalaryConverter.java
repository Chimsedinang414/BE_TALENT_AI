package com.searchjob.jobpostingservice.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.math.BigDecimal;
import java.math.RoundingMode;

@Component
public class SalaryConverter {
    private final BigDecimal usdToVndRate;

    public SalaryConverter(@Value("${jobs.salary.usd-to-vnd-rate:25000}") BigDecimal usdToVndRate) {
        if (usdToVndRate.signum() <= 0) throw new IllegalArgumentException("USD to VND rate must be positive");
        this.usdToVndRate = usdToVndRate;
    }

    public static boolean supports(String currency) {
        return currency == null || "VND".equals(currency) || "USD".equals(currency);
    }

    public Long toVnd(Long amount, String currency, String field) {
        if (amount == null || !supports(currency)) return null;
        if (!"USD".equals(currency)) return amount;
        try {
            return BigDecimal.valueOf(amount).multiply(usdToVndRate).setScale(0, RoundingMode.HALF_UP).longValueExact();
        } catch (ArithmeticException e) {
            throw JobPostService.invalid(field, "Salary exceeds the supported VND range");
        }
    }
}
