package com.martin.risk.api;

import com.jayway.jsonpath.JsonPath;
import com.martin.risk.data.Organization;
import com.martin.risk.data.OrganizationRepository;
import com.martin.risk.data.PaymentRecordRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Part III: roles, per-organization profile, isolation when changing data by id.
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AccessApiTest {

    // C2, 1000 EUR, new recipient, 03:00 -> R2 (+25) + R4 (+15) = 40
    private static String payment(String recipient) {
        return """
                {"clientId":"C2","amount":1000,"currency":"EUR","recipientId":"%s",
                 "country":"LT","timestamp":"2026-11-10T03:00:00"}""".formatted(recipient);
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    OrganizationRepository organizations;

    @Autowired
    PaymentRecordRepository payments;

    private String send(String key, String body) throws Exception {
        return mvc.perform(post("/payments").header("X-API-Key", key)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
    }

    private Long sendAndGetId(String key, String body) throws Exception {
        return ((Number) JsonPath.read(send(key, body), "$.paymentId")).longValue();
    }

    @Test
    void integrationRoleCannotChangeProfile() throws Exception {
        mvc.perform(put("/profile").header("X-API-Key", "integr-key-a")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reviewThreshold\":50,\"blockThreshold\":80}"))
                .andExpect(status().isForbidden());

        Organization a = organizations.findById("ORG_A").orElseThrow();
        assertEquals(40, a.getReviewThreshold());
    }

    @Test
    void profileChangeAffectsOnlyOwnOrganization() throws Exception {
        assertEquals("REVIEW", JsonPath.read(send("demo-key-a", payment("R-77")), "$.decision"));

        mvc.perform(put("/profile").header("X-API-Key", "demo-key-a")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reviewThreshold\":50,\"blockThreshold\":80}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationId").value("ORG_A"));

        // same kind of payment (score 40): A now APPROVE, B still BLOCK with its own 25/40
        assertEquals("APPROVE", JsonPath.read(send("demo-key-a", payment("R-78")), "$.decision"));
        assertEquals("BLOCK", JsonPath.read(send("demo-key-b", payment("R-79")), "$.decision"));
        Organization b = organizations.findById("ORG_B").orElseThrow();
        assertEquals(25, b.getReviewThreshold());
        assertEquals(40, b.getBlockThreshold());
    }

    @Test
    void invalidProfileIsRejected() throws Exception {
        mvc.perform(put("/profile").header("X-API-Key", "demo-key-a")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reviewThreshold\":70,\"blockThreshold\":40}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminCanReviewOwnPaymentButIntegrationCannot() throws Exception {
        Long id = sendAndGetId("demo-key-a", payment("R-77"));   // REVIEW in ORG_A

        mvc.perform(post("/payments/" + id + "/review").header("X-API-Key", "integr-key-a")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(post("/payments/" + id + "/review").header("X-API-Key", "demo-key-a")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewDecision").value("APPROVE"));
    }

    @Test
    void orgACannotChangeOrgBPayment() throws Exception {
        Long id = sendAndGetId("demo-key-b", payment("R-77"));   // belongs to ORG_B

        mvc.perform(post("/payments/" + id + "/review").header("X-API-Key", "demo-key-a")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"decision\":\"APPROVE\"}"))
                .andExpect(status().isNotFound());

        assertNull(payments.findById(id).orElseThrow().getReviewDecision());
    }
}
