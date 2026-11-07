package com.searchjob.jobpostingservice;

import com.searchjob.jobpostingservice.exception.JobException;
import com.searchjob.jobpostingservice.service.SalaryConverter;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class SalaryConverterTests {
    @Test void convertsUsdAndPreservesVndAndMissingBounds() {
        var converter = new SalaryConverter(new BigDecimal("25000"));
        assertEquals(25000000L, converter.toVnd(1000L, "USD", "salaryMin"));
        assertEquals(123L, converter.toVnd(123L, "VND", "salaryMin"));
        assertEquals(123L, converter.toVnd(123L, null, "salaryMin"));
        assertEquals(0L, converter.toVnd(0L, "USD", "salaryMin"));
        assertNull(converter.toVnd(null, "USD", "salaryMin"));
        assertNull(converter.toVnd(100L, "EUR", "salaryMin"));
    }

    @Test void roundsToWholeVndAndRejectsOverflowAndInvalidRates() {
        var converter = new SalaryConverter(new BigDecimal("25000.5"));
        assertEquals(25001L, converter.toVnd(1L, "USD", "salaryMin"));
        assertThrows(JobException.class, () -> converter.toVnd(Long.MAX_VALUE, "USD", "salaryMax"));
        assertThrows(IllegalArgumentException.class, () -> new SalaryConverter(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new SalaryConverter(BigDecimal.ONE.negate()));
    }
}
