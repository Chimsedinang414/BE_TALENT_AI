package com.searchjob.subscription.controller;

import com.searchjob.subscription.dto.response.PlanResponse;
import com.searchjob.subscription.exception.GlobalExceptionHandler;
import com.searchjob.subscription.exception.PlanNotFoundException;
import com.searchjob.subscription.service.PlanService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PlanControllerTest {

    private MockMvc mockMvc;
    private StubPlanService planService;

    @BeforeEach
    void setUp() {
        planService = new StubPlanService();
        PlanController controller = new PlanController(planService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/plans returns 200 OK with list of plans")
    void should_return_all_plans() throws Exception {
        mockMvc.perform(get("/api/v1/plans"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$[0].code").value("BASIC"))
                .andExpect(jsonPath("$[0].price").value(499000));
    }

    @Test
    @DisplayName("GET /api/v1/plans/{code} returns 200 OK with plan details")
    void should_return_plan_by_code() throws Exception {
        mockMvc.perform(get("/api/v1/plans/BASIC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value("BASIC"))
                .andExpect(jsonPath("$.features.MAX_POSTS").value(10));
    }

    @Test
    @DisplayName("GET /api/v1/plans/{code} returns 404 NOT_FOUND when code does not exist")
    void should_return_404_when_plan_not_found() throws Exception {
        mockMvc.perform(get("/api/v1/plans/UNKNOWN"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("PLAN_NOT_FOUND"));
    }

    private static class StubPlanService extends PlanService {
        public StubPlanService() {
            super(null);
        }

        @Override
        public List<PlanResponse> getAllActivePlans() {
            return List.of(new PlanResponse(
                    UUID.randomUUID(),
                    "BASIC",
                    "Gói Tiêu Chuẩn",
                    "Desc",
                    BigDecimal.valueOf(499000),
                    "VND",
                    30,
                    Map.of("MAX_POSTS", 10, "AI_MATCHING", true)
            ));
        }

        @Override
        public PlanResponse getPlanByCode(String code) {
            if ("BASIC".equalsIgnoreCase(code)) {
                return new PlanResponse(
                        UUID.randomUUID(),
                        "BASIC",
                        "Gói Tiêu Chuẩn",
                        "Desc",
                        BigDecimal.valueOf(499000),
                        "VND",
                        30,
                        Map.of("MAX_POSTS", 10, "AI_MATCHING", true)
                );
            }
            throw new PlanNotFoundException("Plan not found: " + code);
        }
    }
}

