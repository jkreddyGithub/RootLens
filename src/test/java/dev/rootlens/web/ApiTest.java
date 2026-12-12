package dev.rootlens.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Step 4 verification: the submission's API surface works end to end —
 * reindex, status, ask, bug analysis, checkout, and order RCA.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void ragEndpointsWork() throws Exception {
        mvc.perform(post("/api/rag/reindex"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.chunkCount").isNumber())
                .andExpect(jsonPath("$.vectorAvailable").value(true));

        mvc.perform(get("/api/rag/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.embeddingModel").value("local-tfidf-hashing-384"));

        mvc.perform(post("/api/rag/ask")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"question\":\"coupon discount shipping subtotal\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("HYBRID"))
                .andExpect(jsonPath("$.passages[0].symbol").value("PricingService.applyCoupon"));

        mvc.perform(get("/api/rag/chunks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].symbol").exists());

        mvc.perform(get("/api/rag/chunks/0/embedding"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.dimensions").value(384));
    }

    @Test
    void bugAnalysisNamesDefectMethods() throws Exception {
        mvc.perform(post("/api/rag/reindex")).andExpect(status().isOk());

        mvc.perform(post("/api/bugs/coupon/analyze"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passages[0].chunk.symbol")
                        .value("PricingService.applyCoupon"));

        mvc.perform(post("/api/bugs/payment/analyze"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passages[0].chunk.symbol")
                        .value("PaymentService.chargeWithRetry"));

        mvc.perform(post("/api/bugs/inventory/analyze"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passages[0].chunk.symbol")
                        .value("InventoryService.reserve"));

        mvc.perform(post("/api/bugs/nope/analyze"))
                .andExpect(status().isNotFound());
    }

    @Test
    void checkoutAndOrderRcaWork() throws Exception {
        mvc.perform(post("/api/rag/reindex")).andExpect(status().isOk());

        String body = mvc.perform(post("/api/shop/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"customerId\":\"jay\",\"items\":[{\"productId\":\"p-keyboard\",\"quantity\":1}],\"couponCode\":\"SAVE10\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").exists())
                .andReturn().getResponse().getContentAsString();

        String orderId = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        mvc.perform(get("/api/shop/orders/" + orderId + "/rca"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("order:" + orderId))
                .andExpect(jsonPath("$.explanation").exists());
    }

    @Test
    void developerPagesServe() throws Exception {
        mvc.perform(get("/dev.html")).andExpect(status().isOk());
        mvc.perform(get("/view.html")).andExpect(status().isOk());
        mvc.perform(get("/visual.html")).andExpect(status().isOk());
    }
}
