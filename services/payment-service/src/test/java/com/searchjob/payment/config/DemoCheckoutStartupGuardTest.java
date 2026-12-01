package com.searchjob.payment.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class DemoCheckoutStartupGuardTest {

    @Test
    void refusesToStartWhenDemoCheckoutIsEnabled() {
        assertThrows(IllegalStateException.class, () -> new DemoCheckoutStartupGuard(true));
    }

    @Test
    void startsWhenDemoCheckoutIsDisabled() {
        assertDoesNotThrow(() -> new DemoCheckoutStartupGuard(false));
    }
}
