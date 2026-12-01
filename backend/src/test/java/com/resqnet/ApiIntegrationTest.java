package com.resqnet;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

/** End-to-end API tests on the in-memory database (AI service offline, so the fallback rule is used). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
@TestPropertySource(properties = "app.ai.url=http://127.0.0.1:1")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class ApiIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    /** Passwords changed during a test (accounts with a temporary password must choose a new one first). */
    private final java.util.Map<String, String> changed = new java.util.HashMap<>();

    /** Signs in; if the account still has a temporary password, replaces it first (as the app forces). */
    private String token(String user, String pass) throws Exception {
        String pw = changed.getOrDefault(user, pass);
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + user + "\",\"password\":\"" + pw + "\"}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode res = json.readTree(body);
        String bearer = "Bearer " + res.get("token").asText();
        if (res.get("user").get("mustChangePassword").asBoolean()) {
            String next = pw + "-new";
            String changedBody = mvc.perform(post("/api/auth/change-password").header("Authorization", bearer).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"currentPassword\":\"" + pw + "\",\"newPassword\":\"" + next + "\"}")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            changed.put(user, next);
            bearer = "Bearer " + json.readTree(changedBody).get("token").asText(); // the old token is revoked
        }
        return bearer;
    }

    private String admin() throws Exception { return token("admin.vadodara", "admin@123"); }

    @Test
    void loginChecksPasswordAndRole() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin.vadodara\",\"password\":\"wrong\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Wrong username or password."));
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"field.vadodara\",\"password\":\"field@123\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin.vadodara\",\"password\":\"admin@123\",\"role\":\"ADMIN\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andExpect(jsonPath("$.token", not(emptyString())));
    }

    @Test
    void apiNeedsAValidToken() throws Exception {
        mvc.perform(get("/api/incidents")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/incidents").header("Authorization", "Bearer not.a.token")).andExpect(status().isUnauthorized());
    }

    @Test
    void seededQueueIsSortedByPriority() throws Exception {
        mvc.perform(get("/api/incidents").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(8)))
                .andExpect(jsonPath("$[0].location").value("Kutch – Bhuj"))
                .andExpect(jsonPath("$[*].priority", contains("P1", "P1", "P1", "P2", "P2", "P3", "P3", "P3")));
    }

    @Test
    void fieldWorkerCanReportButNotAllocate() throws Exception {
        String fw = token("field.vadodara", "field@123");
        mvc.perform(post("/api/incidents").header("Authorization", fw).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Vadodara\",\"area\":\"Alkapuri\",\"disasterType\":\"Flood\",\"severity\":\"High\",\"peopleAffected\":1200}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.priority").value("P1"))
                .andExpect(jsonPath("$.locationRisk").value(4))
                .andExpect(jsonPath("$.reportedBy").value("field.vadodara"));
        mvc.perform(post("/api/allocations").header("Authorization", fw).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"incidentId\":1042,\"items\":[{\"resourceId\":1,\"quantity\":10}]}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Only administrators can do this."));
        mvc.perform(patch("/api/incidents/1042/resolve").header("Authorization", fw)).andExpect(status().isForbidden());
    }

    @Test
    void reportIsValidated() throws Exception {
        mvc.perform(post("/api/incidents").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Vadodara\",\"area\":\"\",\"disasterType\":\"Flood\",\"severity\":\"High\",\"peopleAffected\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/incidents").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Atlantis\",\"area\":\"X\",\"disasterType\":\"Flood\",\"severity\":\"High\",\"peopleAffected\":5}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Unknown district: Atlantis"));
    }

    @Test
    void allocationIsAllOrNothingAndReducesStock() throws Exception {
        String a = admin();
        // food 2400 is fine but 1000 medical kits is more than the 450 available: nothing must be saved
        mvc.perform(post("/api/allocations").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"incidentId\":1042,\"items\":[{\"resourceId\":1,\"quantity\":2400},{\"resourceId\":3,\"quantity\":1000}]}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.message").value("Only 450 medical kits available."));
        mvc.perform(get("/api/resources").header("Authorization", a)).andExpect(jsonPath("$[0].availableQuantity").value(3800));

        mvc.perform(post("/api/allocations").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"incidentId\":1042,\"items\":[{\"resourceId\":1,\"quantity\":2400},{\"resourceId\":2,\"quantity\":480},{\"resourceId\":3,\"quantity\":0}]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].allocatedBy").value("admin.vadodara"));
        mvc.perform(get("/api/resources").header("Authorization", a))
                .andExpect(jsonPath("$[0].availableQuantity").value(1400))
                .andExpect(jsonPath("$[1].availableQuantity").value(1680));
        mvc.perform(get("/api/allocations/1042").header("Authorization", a)).andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void resolvedIncidentLeavesQueueAndCannotBeAllocated() throws Exception {
        String a = admin();
        mvc.perform(patch("/api/incidents/1041/resolve").header("Authorization", a))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("RESOLVED"));
        mvc.perform(get("/api/incidents").header("Authorization", a)).andExpect(jsonPath("$", hasSize(7)));
        mvc.perform(post("/api/allocations").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"incidentId\":1041,\"items\":[{\"resourceId\":1,\"quantity\":5}]}"))
                .andExpect(status().isConflict());
    }

    @Test
    void referenceDataComesFromTheDatabase() throws Exception {
        mvc.perform(get("/api/meta").header("Authorization", admin()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.districts", hasSize(33)))
                .andExpect(jsonPath("$.districts[?(@.name=='Valsad')].riskScore", contains(4)))
                .andExpect(jsonPath("$.severities[*].name", contains("Low", "Medium", "High")))
                .andExpect(jsonPath("$.severities[*].multiplier", contains(1.0, 1.5, 2.0)))
                .andExpect(jsonPath("$.disasterTypes", hasSize(6)));
    }

    @Test
    void incidentKeepsTheRecommendationItWasAssessedWith() throws Exception {
        String a = admin();
        mvc.perform(get("/api/incidents/1042").header("Authorization", a))
                .andExpect(jsonPath("$.severityMultiplier").value(2.0))
                .andExpect(jsonPath("$.recommendedResources['Food packets']").value(2400))
                .andExpect(jsonPath("$.recommendedResources['Water cans']").value(480))
                .andExpect(jsonPath("$.recommendedResources['Medical kits']").value(48))
                .andExpect(jsonPath("$.recommendedResources['Rescue personnel']").value(24));

        // an administrator changes the High multiplier and the food rate
        mvc.perform(put("/api/settings/severity/High").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                .content("{\"multiplier\":3.0}")).andExpect(status().isOk());
        mvc.perform(put("/api/resources/1/rate").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                .content("{\"ratePerPerson\":0.5,\"minQuantity\":10}")).andExpect(status().isOk());

        // a new report uses the new values: food = ceil(1200 x 0.5 x 3.0) = 1800, water = 1200 x 0.2 x 3.0 = 720
        mvc.perform(post("/api/incidents").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Vadodara\",\"area\":\"Alkapuri\",\"disasterType\":\"Flood\",\"severity\":\"High\",\"peopleAffected\":1200}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.severityMultiplier").value(3.0))
                .andExpect(jsonPath("$.recommendedResources['Food packets']").value(1800))
                .andExpect(jsonPath("$.recommendedResources['Water cans']").value(720));
        // the old incident keeps what it was assessed with
        mvc.perform(get("/api/incidents/1042").header("Authorization", a))
                .andExpect(jsonPath("$.severityMultiplier").value(2.0))
                .andExpect(jsonPath("$.recommendedResources['Food packets']").value(2400));

        mvc.perform(put("/api/settings/severity/High").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                .content("{\"multiplier\":0}")).andExpect(status().isBadRequest());
    }

    @Test
    void newResourceTypeIsStockedAndRecommended() throws Exception {
        String a = admin();
        mvc.perform(post("/api/resources/types").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resourceType\":\"Blankets\",\"initialQuantity\":500,\"ratePerPerson\":0.5,\"minQuantity\":0}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.availableQuantity").value(500));
        mvc.perform(post("/api/resources/types").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resourceType\":\"blankets\",\"initialQuantity\":1,\"ratePerPerson\":1,\"minQuantity\":0}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/incidents").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Surat\",\"area\":\"Adajan\",\"disasterType\":\"Flood\",\"severity\":\"Low\",\"peopleAffected\":300}"))
                .andExpect(jsonPath("$.recommendedResources.Blankets").value(150));
    }

    @Test
    void administratorsManageAccounts() throws Exception {
        String a = admin();
        mvc.perform(post("/api/users").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"field.surat\",\"password\":\"surat@1234\",\"role\":\"FIELD_WORKER\",\"district\":\"Surat\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.active").value(true));
        mvc.perform(post("/api/users").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"field.surat\",\"password\":\"another@123\",\"role\":\"FIELD_WORKER\",\"district\":\"Surat\"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/users").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"x\",\"password\":\"short\",\"role\":\"FIELD_WORKER\",\"district\":\"Surat\"}"))
                .andExpect(status().isBadRequest());

        String surat = token("field.surat", "surat@1234");
        mvc.perform(get("/api/users").header("Authorization", surat)).andExpect(status().isForbidden());
        long id = json.readTree(mvc.perform(get("/api/users").header("Authorization", a)).andReturn().getResponse().getContentAsString())
                .findParents("username").stream().filter(n -> n.get("username").asText().equals("field.surat"))
                .findFirst().orElseThrow().get("id").asLong();

        // disabling takes effect at once: the existing token stops working and login is refused
        mvc.perform(patch("/api/users/" + id).header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}")).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/incidents").header("Authorization", surat)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"field.surat\",\"password\":\"" + changed.get("field.surat") + "\"}"))
                .andExpect(status().isForbidden());

        // an administrator cannot disable their own account
        long adminId = json.readTree(mvc.perform(get("/api/users").header("Authorization", a)).andReturn().getResponse().getContentAsString())
                .findParents("username").stream().filter(n -> n.get("username").asText().equals("admin.vadodara"))
                .findFirst().orElseThrow().get("id").asLong();
        mvc.perform(patch("/api/users/" + adminId).header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\":false}")).andExpect(status().isConflict());
    }

    @Test
    void temporaryPasswordMustBeChangedFirst() throws Exception {
        String body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"admin.vadodara\",\"password\":\"admin@123\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.mustChangePassword").value(true))
                .andReturn().getResponse().getContentAsString();
        String t = "Bearer " + json.readTree(body).get("token").asText();
        mvc.perform(get("/api/incidents").header("Authorization", t))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.message").value("Please change your password before continuing."));
        mvc.perform(get("/api/auth/me").header("Authorization", t)).andExpect(status().isOk());
        mvc.perform(post("/api/auth/change-password").header("Authorization", t).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"wrong-one\",\"newPassword\":\"Vadodara@2026\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("The current password is wrong."));
        mvc.perform(post("/api/auth/change-password").header("Authorization", t).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"admin@123\",\"newPassword\":\"admin@123\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/auth/change-password").header("Authorization", t).contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"admin@123\",\"newPassword\":\"Vadodara@2026\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.mustChangePassword").value(false));
        mvc.perform(get("/api/incidents").header("Authorization", t)).andExpect(status().isUnauthorized()); // old token revoked
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin.vadodara\",\"password\":\"admin@123\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void reportCanBeUpdatedAndIsReassessed() throws Exception {
        String fw = token("field.vadodara", "field@123");
        // Vadodara flood 1042 was reported by field.vadodara: 1,200 people, High
        mvc.perform(put("/api/incidents/1042").header("Authorization", fw).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Vadodara\",\"area\":\"Sayajigunj\",\"disasterType\":\"Flood\",\"severity\":\"High\",\"peopleAffected\":3000,\"notes\":\"Water rising further.\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.peopleAffected").value(3000))
                .andExpect(jsonPath("$.recommendedResources['Food packets']").value(6000))
                .andExpect(jsonPath("$.updatedAt", notNullValue()));
        mvc.perform(get("/api/incidents/1042/updates").header("Authorization", fw))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].updatedBy").value("field.vadodara"))
                .andExpect(jsonPath("$[0].changes").value("People affected 1,200 → 3,000; Notes updated"));
        // the same values again: nothing to change
        mvc.perform(put("/api/incidents/1042").header("Authorization", fw).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Vadodara\",\"area\":\"Sayajigunj\",\"disasterType\":\"Flood\",\"severity\":\"High\",\"peopleAffected\":3000,\"notes\":\"Water rising further.\"}"))
                .andExpect(status().isBadRequest());
        // a field worker cannot update someone else's report; an administrator can
        mvc.perform(put("/api/incidents/1035").header("Authorization", fw).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Kutch\",\"area\":\"Bhuj\",\"disasterType\":\"Earthquake\",\"severity\":\"High\",\"peopleAffected\":6000}"))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/incidents/1035").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Kutch\",\"area\":\"Bhuj\",\"disasterType\":\"Earthquake\",\"severity\":\"High\",\"peopleAffected\":6000}"))
                .andExpect(status().isOk());
    }

    @Test
    void resolvingRecordsWhoAndWhen() throws Exception {
        mvc.perform(patch("/api/incidents/1040/resolve").header("Authorization", admin()))
                .andExpect(jsonPath("$.resolvedBy").value("admin.vadodara"))
                .andExpect(jsonPath("$.resolvedAt", notNullValue()));
        mvc.perform(put("/api/incidents/1040").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Junagadh\",\"area\":\"Girnar\",\"disasterType\":\"Landslide\",\"severity\":\"High\",\"peopleAffected\":150}"))
                .andExpect(status().isConflict());
    }

    @Test
    void incidentsCanBeFilteredByDistrict() throws Exception {
        String a = admin();
        mvc.perform(get("/api/incidents?district=Vadodara").header("Authorization", a))
                .andExpect(jsonPath("$", hasSize(1))).andExpect(jsonPath("$[0].district").value("Vadodara"));
        mvc.perform(get("/api/incidents?district=Valsad").header("Authorization", a)).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/incidents?status=ALL").header("Authorization", a)).andExpect(jsonPath("$", hasSize(8)));
    }

    private org.springframework.test.web.servlet.ResultActions verify(String auth, long id, String priority, String reason) throws Exception {
        return mvc.perform(put("/api/incidents/" + id + "/priority").header("Authorization", auth).contentType(MediaType.APPLICATION_JSON)
                .content("{\"priority\":\"" + priority + "\"" + (reason == null ? "" : ",\"reason\":\"" + reason + "\"") + "}"));
    }

    @Test
    void administratorConfirmsOrCorrectsThePriority() throws Exception {
        String a = admin();
        // Surat flood 1039: the AI said P2
        mvc.perform(get("/api/incidents/1039").header("Authorization", a)).andExpect(jsonPath("$.aiPriority").value("P2"));
        verify(a, 1039, "P1", null).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Give a reason when you change the AI's priority."));
        verify(a, 1039, "P1", "Hospital in the flooded area").andExpect(status().isOk())
                .andExpect(jsonPath("$.priority").value("P1"))
                .andExpect(jsonPath("$.aiPriority").value("P2"))
                .andExpect(jsonPath("$.verifiedBy").value("admin.vadodara"))
                .andExpect(jsonPath("$.verificationReason").value("Hospital in the flooded area"));
        mvc.perform(get("/api/incidents/1039/updates").header("Authorization", a))
                .andExpect(jsonPath("$[0].changes").value("Priority corrected by administrator: AI said P2, set to P1 — Hospital in the flooded area"))
                .andExpect(jsonPath("$[0].priorityBefore").value("P2")).andExpect(jsonPath("$[0].priorityAfter").value("P1"));
        // the corrected incident now sorts with the P1s
        mvc.perform(get("/api/incidents").header("Authorization", a))
                .andExpect(jsonPath("$[*].priority", contains("P1", "P1", "P1", "P1", "P2", "P3", "P3", "P3")));
        // confirming the AI needs no reason; field workers cannot verify
        verify(a, 1042, "P1", null).andExpect(status().isOk()).andExpect(jsonPath("$.verifiedBy").value("admin.vadodara"));
        verify(token("field.vadodara", "field@123"), 1042, "P2", "x").andExpect(status().isForbidden());
        verify(a, 1042, "P7", "x").andExpect(status().isBadRequest());
    }

    @Test
    void updatingAReportClearsTheVerifiedPriority() throws Exception {
        String a = admin();
        verify(a, 1039, "P1", "Hospital in the flooded area").andExpect(status().isOk());
        mvc.perform(put("/api/incidents/1039").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"district\":\"Surat\",\"area\":\"Varachha\",\"disasterType\":\"Flood\",\"severity\":\"Low\",\"peopleAffected\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.verifiedBy").value(nullValue()))
                .andExpect(jsonPath("$.priority").value(org.hamcrest.Matchers.oneOf("P2", "P3")));
        mvc.perform(get("/api/incidents/1039/updates").header("Authorization", a))
                .andExpect(jsonPath("$[0].changes", containsString("Verified priority cleared")));
    }

    @Test
    void retrainingNeedsVerifiedIncidentsAndTheAiService() throws Exception {
        String a = admin();
        mvc.perform(get("/api/model").header("Authorization", a))
                .andExpect(status().isOk()).andExpect(jsonPath("$.verifiedIncidents").value(0))
                .andExpect(jsonPath("$.ai").value(nullValue()));   // AI service is offline in tests
        mvc.perform(post("/api/model/retrain").header("Authorization", a))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message", containsString("(now 0)")));
        verify(a, 1039, "P1", "Hospital in the flooded area");
        verify(a, 1041, "P3", null);
        verify(a, 1040, "P2", null);
        mvc.perform(get("/api/model").header("Authorization", a))
                .andExpect(jsonPath("$.verifiedIncidents").value(3)).andExpect(jsonPath("$.corrections").value(1));
        mvc.perform(post("/api/model/retrain").header("Authorization", a))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("The AI service is not reachable. Start it and try again."));
        mvc.perform(post("/api/model/retrain").header("Authorization", token("field.vadodara", "field@123")))
                .andExpect(status().isForbidden());
    }

    // ---------------------------------------------------------------- security hardening

    @Test
    void passwordChangeAndResetRevokeEarlierTokens() throws Exception {
        String a = admin();
        String fw = token("field.vadodara", "field@123");
        mvc.perform(get("/api/incidents").header("Authorization", fw)).andExpect(status().isOk());
        long id = json.readTree(mvc.perform(get("/api/users").header("Authorization", a)).andReturn().getResponse().getContentAsString())
                .findParents("username").stream().filter(n -> n.get("username").asText().equals("field.vadodara"))
                .findFirst().orElseThrow().get("id").asLong();
        mvc.perform(patch("/api/users/" + id).header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                .content("{\"password\":\"Temporary@123\"}")).andExpect(status().isOk());
        mvc.perform(get("/api/incidents").header("Authorization", fw)).andExpect(status().isUnauthorized());
    }

    @Test
    void repeatedWrongPasswordsLockTheUsername() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\":\"field.vadodara\",\"password\":\"guess-" + i + "\"}")).andExpect(status().isUnauthorized());
        }
        // locked now, even with the right password
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"field.vadodara\",\"password\":\"field@123\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.message", startsWith("Too many failed sign-in attempts")));
        // other accounts are not affected
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\":\"admin.vadodara\",\"password\":\"admin@123\"}")).andExpect(status().isOk());
    }

    @Test
    void unknownUserAndWrongPasswordGiveTheSameAnswer() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"nobody.here\",\"password\":\"whatever1\"}"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.message").value("Wrong username or password."));
        String tooLong = "x".repeat(80);
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"field.vadodara\",\"password\":\"" + tooLong + "\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/users").header("Authorization", admin()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"field.new\",\"password\":\"" + "é".repeat(40) + "\",\"role\":\"FIELD_WORKER\",\"district\":\"Surat\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("The password is too long (at most 72 bytes)."));
    }

    @Test
    void injectionAttemptsAreStoredAsPlainTextAndNeverExecuted() throws Exception {
        String a = admin();
        // SQL-like input is just text: queries are parameterised, so nothing is executed and nothing breaks
        String sql = "Bhuj'; DROP TABLE incidents; --";
        // HTML/script input is stored as text (the React frontend escapes it when showing it)
        String html = "<img src=x onerror=alert(1)>";
        String body = mvc.perform(post("/api/incidents").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("district", "Kutch", "area", sql, "disasterType", "Flood",
                                "severity", "Low", "peopleAffected", 10, "notes", html + "\u202E\u200B hidden\u0007"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.area").value(sql))
                .andReturn().getResponse().getContentAsString();
        // control, zero-width and right-to-left override characters are removed
        org.junit.jupiter.api.Assertions.assertEquals(html + " hidden", json.readTree(body).get("notes").asText());
        mvc.perform(get("/api/incidents?status=ALL").header("Authorization", a)).andExpect(jsonPath("$", hasSize(9)));
        // a district filter with SQL in it simply matches nothing
        mvc.perform(get("/api/incidents?district=" + java.net.URLEncoder.encode("x' OR '1'='1", java.nio.charset.StandardCharsets.UTF_8))
                .header("Authorization", a)).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));
        // a non-numeric id is a clean 400, not a server error
        mvc.perform(get("/api/incidents/1;DROP").header("Authorization", a)).andExpect(status().isBadRequest());
    }

    @Test
    void responsesCarrySecurityHeaders() throws Exception {
        mvc.perform(get("/api/health"))
                .andExpect(header().string("Content-Security-Policy", "default-src 'none'; frame-ancestors 'none'"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"));
    }

    @Test
    void stockHistoryAddsUp() throws Exception {
        String a = admin();
        JsonNode resources = json.readTree(mvc.perform(get("/api/resources").header("Authorization", a)).andReturn().getResponse().getContentAsString());
        JsonNode history = json.readTree(mvc.perform(get("/api/resources/history").header("Authorization", a)).andReturn().getResponse().getContentAsString());
        for (JsonNode r : resources) {
            int added = 0, net = 0;
            for (JsonNode h : history) {
                if (!h.get("resourceType").asText().equals(r.get("resourceType").asText())) continue;
                net += h.get("change").asInt();
                if (h.get("change").asInt() > 0) added += h.get("change").asInt();
            }
            org.junit.jupiter.api.Assertions.assertEquals(r.get("totalQuantity").asInt(), added, r.get("resourceType").asText() + " total");
            org.junit.jupiter.api.Assertions.assertEquals(r.get("availableQuantity").asInt(), net, r.get("resourceType").asText() + " available");
        }
    }

    @Test
    void addingStockIsLogged() throws Exception {
        String a = admin();
        mvc.perform(post("/api/resources").header("Authorization", a).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"resourceId\":1,\"quantity\":5000}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.availableQuantity").value(8800))
                .andExpect(jsonPath("$.totalQuantity").value(17000));
        String hist = mvc.perform(get("/api/resources/history").header("Authorization", a))
                .andReturn().getResponse().getContentAsString();
        JsonNode first = json.readTree(hist).get(0);
        org.junit.jupiter.api.Assertions.assertEquals(5000, first.get("change").asInt());
    }
}
