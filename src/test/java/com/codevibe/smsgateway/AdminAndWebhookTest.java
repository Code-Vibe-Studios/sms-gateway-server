package com.codevibe.smsgateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.codevibe.smsgateway.alert.AlertService;
import com.codevibe.smsgateway.service.WebhookService;
import com.codevibe.smsgateway.util.Hashing;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminAndWebhookTest {

    private static final String ADMIN = "Bearer test-admin";

    @Autowired
    MockMvc mvc;
    @Autowired
    WebhookService webhooks;
    @SpyBean
    AlertService alerts;

    private String json(ResultActions r, String path) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path).toString();
    }

    private ResultActions adminPost(String path, String body) throws Exception {
        return mvc.perform(post(path).header("Authorization", ADMIN).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions adminPut(String path, String body) throws Exception {
        return mvc.perform(put(path).header("Authorization", ADMIN).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions adminGet(String path) throws Exception {
        return mvc.perform(get(path).header("Authorization", ADMIN));
    }

    private String newClient() throws Exception {
        return json(adminPost("/v1/admin/clients", "{\"name\":\"C-" + UUID.randomUUID() + "\"}").andExpect(status().isCreated()), "$.id");
    }

    @Test
    void templateCanBeEditedAndListed() throws Exception {
        String client = newClient();
        String tpl = json(adminPost("/v1/admin/clients/" + client + "/templates",
                "{\"name\":\"otp\",\"body\":\"Old {{otp}}\",\"ttl_seconds\":120}"), "$.id");

        adminPut("/v1/admin/clients/" + client + "/templates/" + tpl, "{\"body\":\"New {{otp}}\",\"ttl_seconds\":60}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.body").value("New {{otp}}"))
                .andExpect(jsonPath("$.ttl_seconds").value(60))
                .andExpect(jsonPath("$.name").value("otp"));
        adminGet("/v1/admin/clients/" + client + "/templates").andExpect(jsonPath("$[0].body").value("New {{otp}}"));

        // Another client's template cannot be edited through this client.
        String other = newClient();
        adminPut("/v1/admin/clients/" + other + "/templates/" + tpl, "{\"body\":\"x\"}").andExpect(status().isNotFound());
        // Renaming onto an existing name is refused.
        adminPost("/v1/admin/clients/" + client + "/templates", "{\"name\":\"other\",\"body\":\"B\"}");
        adminPut("/v1/admin/clients/" + client + "/templates/" + tpl, "{\"name\":\"other\"}").andExpect(status().isConflict());
    }

    @Test
    void keysAreListedAndRevocationBlocksTheKey() throws Exception {
        String client = newClient();
        ResultActions created = adminPost("/v1/admin/clients/" + client + "/keys", "{}");
        String keyId = json(created, "$.id");
        String apiKey = json(created, "$.api_key");

        adminGet("/v1/admin/clients/" + client + "/keys")
                .andExpect(jsonPath("$[0].prefix").exists())
                .andExpect(jsonPath("$[0].api_key").doesNotExist())
                .andExpect(jsonPath("$[0].revoked_at").doesNotExist());

        mvc.perform(get("/v1/messages/msg_none").header("Authorization", "Bearer " + apiKey)).andExpect(status().isNotFound());
        mvc.perform(delete("/v1/admin/keys/" + keyId).header("Authorization", ADMIN)).andExpect(status().isNoContent());
        mvc.perform(get("/v1/messages/msg_none").header("Authorization", "Bearer " + apiKey)).andExpect(status().isUnauthorized());
        adminGet("/v1/admin/clients/" + client + "/keys").andExpect(jsonPath("$[0].revoked_at").exists());
    }

    @Test
    void adminEndpointsNeedTheAdminToken() throws Exception {
        mvc.perform(get("/v1/admin/queue")).andExpect(status().isUnauthorized());
        mvc.perform(get("/v1/admin/clients").header("Authorization", "Bearer nope")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminPageIsServed() throws Exception {
        mvc.perform(get("/admin")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/admin/index.html")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("SMS Gateway")));
    }

    @Test
    void webhookIsRejectedForBadUrlsAndCanBeRemoved() throws Exception {
        String client = newClient();
        adminPut("/v1/admin/clients/" + client + "/webhook", "{\"url\":\"ftp://x.example\"}")
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("INVALID_WEBHOOK_URL"));
        adminPut("/v1/admin/clients/" + client + "/webhook", "{\"url\":\"https://tmt.example.com/hook\"}")
                .andExpect(jsonPath("$.secret").exists());
        adminGet("/v1/admin/clients").andExpect(jsonPath("$[?(@.id==" + client + ")].webhook_url").value("https://tmt.example.com/hook"));
        adminPut("/v1/admin/clients/" + client + "/webhook", "{\"url\":\"\"}").andExpect(jsonPath("$.url").doesNotExist());
    }

    @Test
    void finalStatusIsPostedToTheWebhookWithAValidSignature() throws Exception {
        BlockingQueue<String[]> received = new LinkedBlockingQueue<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            received.add(new String[] {body, ex.getRequestHeaders().getFirst("X-Gateway-Timestamp"),
                    ex.getRequestHeaders().getFirst("X-Gateway-Signature")});
            ex.sendResponseHeaders(204, -1);
            ex.close();
        });
        server.start();
        try {
            String client = newClient();
            String apiKey = json(adminPost("/v1/admin/clients/" + client + "/keys", "{}"), "$.api_key");
            adminPost("/v1/admin/clients/" + client + "/templates", "{\"name\":\"otp\",\"body\":\"OTP {{otp}}\"}");
            String secret = json(adminPut("/v1/admin/clients/" + client + "/webhook",
                    "{\"url\":\"http://127.0.0.1:" + server.getAddress().getPort() + "/hook\"}"), "$.secret");

            ResultActions device = adminPost("/v1/admin/devices", "{\"name\":\"p\"}");
            String deviceId = json(device, "$.id");
            String deviceSecret = json(device, "$.secret");
            mvc.perform(post("/v1/device/heartbeat").header("X-Device-Id", deviceId)
                    .header("Authorization", "Bearer " + deviceSecret).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isOk());

            String id = json(mvc.perform(post("/v1/messages").header("Authorization", "Bearer " + apiKey)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"to\":\"+919811100001\",\"template\":\"otp\",\"variables\":{\"otp\":\"987654\"}}"))
                    .andExpect(status().isAccepted()), "$.id");

            // Not final yet: nothing is posted.
            webhooks.deliverDue();
            assertTrue(received.isEmpty());

            for (String step : new String[] {"/ack", "/result"}) {
                mvc.perform(post("/v1/device/jobs/" + id + step).header("X-Device-Id", deviceId)
                        .header("Authorization", "Bearer " + deviceSecret).contentType(MediaType.APPLICATION_JSON)
                        .content(step.equals("/ack") ? "{}" : "{\"status\":\"delivered\"}")).andExpect(status().isOk());
            }

            webhooks.deliverDue();
            String[] hook = received.poll(5, TimeUnit.SECONDS);
            assertNotNull(hook, "webhook was not called");
            assertEquals(id, JsonPath.read(hook[0], "$.id"));
            assertEquals("delivered", JsonPath.read(hook[0], "$.status"));
            assertFalse(hook[0].contains("987654"), "the OTP must never be posted");
            assertFalse(hook[0].contains("9811100001"), "the phone number must never be posted");
            assertEquals("sha256=" + Hashing.hmacSha256Hex(secret, hook[1] + "." + hook[0]), hook[2]);

            // Delivered once only.
            webhooks.deliverDue();
            assertTrue(received.poll(300, TimeUnit.MILLISECONDS) == null);
        } finally {
            server.stop(0);
        }
    }

    @Test
    void queueEndpointListsWaitingMessages() throws Exception {
        adminGet("/v1/admin/queue").andExpect(status().isOk()).andExpect(jsonPath("$.depth").isNumber())
                .andExpect(jsonPath("$.messages").isArray());
    }

    @Test
    void alertFiresOnceWhenFailuresReachTheThresholdAndResetsOnSuccess() {
        alerts.recordOutcome(false, "A");
        alerts.recordOutcome(false, "B");
        verify(alerts, never()).alert(contains("failed in a row"), anyString());
        alerts.recordOutcome(false, "C");
        verify(alerts, times(1)).alert(contains("failed in a row"), anyString());
        alerts.recordOutcome(false, "D");
        verify(alerts, times(1)).alert(contains("failed in a row"), anyString());

        alerts.recordOutcome(true, null);
        alerts.recordOutcome(false, "E");
        alerts.recordOutcome(false, "F");
        verify(alerts, times(1)).alert(contains("failed in a row"), anyString());
        alerts.recordOutcome(false, "G");
        verify(alerts, times(2)).alert(contains("failed in a row"), anyString());
    }
}
