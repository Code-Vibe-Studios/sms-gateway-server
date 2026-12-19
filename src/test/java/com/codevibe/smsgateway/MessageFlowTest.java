package com.codevibe.smsgateway;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MessageFlowTest {

    @Autowired
    MockMvc mvc;

    /** A client with a key and template, plus one phone that has just checked in. */
    private record Fixture(String apiKey, String deviceId, String deviceSecret) {
    }

    private Fixture fixture() throws Exception {
        String clientId = read(admin("/v1/admin/clients", "{\"name\":\"TMT-" + UUID.randomUUID() + "\"}"), "$.id");
        String apiKey = read(admin("/v1/admin/clients/" + clientId + "/keys", "{}"), "$.api_key");
        admin("/v1/admin/clients/" + clientId + "/templates",
                "{\"name\":\"otp_login\",\"body\":\"Your TMT OTP is {{otp}}. Valid for 2 minutes.\",\"ttl_seconds\":120}");
        ResultActions device = admin("/v1/admin/devices", "{\"name\":\"phone-1\"}");
        String deviceId = read(device, "$.id");
        String secret = read(device, "$.secret");
        heartbeat(deviceId, secret);
        return new Fixture(apiKey, deviceId, secret);
    }

    private ResultActions admin(String path, String json) throws Exception {
        return mvc.perform(post(path).header("Authorization", "Bearer test-admin")
                .contentType(MediaType.APPLICATION_JSON).content(json)).andExpect(status().is2xxSuccessful());
    }

    private void heartbeat(String deviceId, String secret) throws Exception {
        mvc.perform(post("/v1/device/heartbeat").header("X-Device-Id", deviceId)
                .header("Authorization", "Bearer " + secret)
                .contentType(MediaType.APPLICATION_JSON).content("{\"battery_percent\":90,\"charging\":true}"))
                .andExpect(status().isOk());
    }

    private ResultActions send(Fixture f, String to, String key, String otp) throws Exception {
        String json = "{\"to\":\"" + to + "\",\"template\":\"otp_login\",\"variables\":{\"otp\":\"" + otp + "\"}"
                + (key == null ? "" : ",\"idempotency_key\":\"" + key + "\"") + "}";
        return mvc.perform(post("/v1/messages").header("Authorization", "Bearer " + f.apiKey())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private ResultActions deviceCall(Fixture f, String path, String json) throws Exception {
        return mvc.perform(post(path).header("X-Device-Id", f.deviceId())
                .header("Authorization", "Bearer " + f.deviceSecret())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String read(ResultActions r, String path) throws Exception {
        return JsonPath.read(r.andReturn().getResponse().getContentAsString(), path).toString();
    }

    @Test
    void messageTravelsFromQueuedToDelivered() throws Exception {
        Fixture f = fixture();
        String id = read(send(f, "+919876543210", null, "482913").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("queued")), "$.id");

        mvc.perform(get("/v1/device/jobs/" + id).header("X-Device-Id", f.deviceId())
                        .header("Authorization", "Bearer " + f.deviceSecret()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.to").value("+919876543210"))
                .andExpect(jsonPath("$.text").value("Your TMT OTP is 482913. Valid for 2 minutes."));

        deviceCall(f, "/v1/device/jobs/" + id + "/ack", "{}").andExpect(jsonPath("$.status").value("dispatched"));
        deviceCall(f, "/v1/device/jobs/" + id + "/result", "{\"status\":\"sent\"}")
                .andExpect(jsonPath("$.status").value("sent"));
        deviceCall(f, "/v1/device/jobs/" + id + "/result", "{\"status\":\"delivered\"}")
                .andExpect(jsonPath("$.status").value("delivered"));

        mvc.perform(get("/v1/messages/" + id).header("Authorization", "Bearer " + f.apiKey()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("delivered"));
    }

    @Test
    void failedSendGoesBackToTheQueueForARetry() throws Exception {
        Fixture f = fixture();
        String id = read(send(f, "+919876543211", null, "111222"), "$.id");
        deviceCall(f, "/v1/device/jobs/" + id + "/ack", "{}");
        deviceCall(f, "/v1/device/jobs/" + id + "/result", "{\"status\":\"failed\",\"reason\":\"RADIO_OFF\"}")
                .andExpect(jsonPath("$.status").value("queued"));
    }

    @Test
    void sameIdempotencyKeyReturnsTheSameMessage() throws Exception {
        Fixture f = fixture();
        String first = read(send(f, "+919876543212", "login-1", "123456"), "$.id");
        String second = read(send(f, "+919876543212", "login-1", "123456"), "$.id");
        org.junit.jupiter.api.Assertions.assertEquals(first, second);
    }

    @Test
    void rejectsBadNumbersCountriesTemplatesAndKeys() throws Exception {
        Fixture f = fixture();
        send(f, "9876543210", null, "1").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_NUMBER"));
        send(f, "+14155550123", null, "1").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("NUMBER_NOT_ALLOWED"));

        mvc.perform(post("/v1/messages").header("Authorization", "Bearer " + f.apiKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"to\":\"+919876543213\",\"template\":\"otp_login\",\"variables\":{}}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("INVALID_TEMPLATE"));

        mvc.perform(post("/v1/messages").header("Authorization", "Bearer sgk_wrong")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"to\":\"+919876543213\",\"template\":\"otp_login\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("INVALID_API_KEY"));
    }

    @Test
    void limitsMessagesPerDestinationNumber() throws Exception {
        Fixture f = fixture();
        for (int i = 0; i < 5; i++) {
            send(f, "+919000000001", "n-" + i, "12345" + i).andExpect(status().isAccepted());
        }
        send(f, "+919000000001", "n-5", "123455").andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.error.code").value("RATE_LIMITED"));
    }

    @Test
    void deviceEndpointsRejectWrongSecret() throws Exception {
        Fixture f = fixture();
        mvc.perform(post("/v1/device/heartbeat").header("X-Device-Id", f.deviceId())
                        .header("Authorization", "Bearer sgd_wrong")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized());
    }
}
