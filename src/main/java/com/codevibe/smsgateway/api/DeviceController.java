package com.codevibe.smsgateway.api;

import com.codevibe.smsgateway.service.DeviceService;
import com.codevibe.smsgateway.service.JobService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Called by the Android phone with X-Device-Id and its secret. */
@RestController
@RequestMapping("/v1/device")
@RequiredArgsConstructor
public class DeviceController {

    private final DeviceService devices;
    private final JobService jobs;

    @PostMapping("/register")
    public ResponseEntity<Void> register(@Valid @RequestBody Dto.RegisterRequest body, HttpServletRequest req) {
        devices.register(deviceId(req), body.fcmToken());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/heartbeat")
    public Dto.HeartbeatResponse heartbeat(@Valid @RequestBody(required = false) Dto.HeartbeatRequest body,
                                           HttpServletRequest req) {
        return new Dto.HeartbeatResponse(devices.heartbeat(deviceId(req), body));
    }

    @GetMapping("/jobs/{id}")
    public Dto.JobView job(@PathVariable String id) {
        return jobs.getJob(id);
    }

    @PostMapping("/jobs/{id}/ack")
    public Dto.StatusResponse ack(@PathVariable String id, HttpServletRequest req) {
        return jobs.ack(deviceId(req), id);
    }

    @PostMapping("/jobs/{id}/result")
    public Dto.StatusResponse result(@PathVariable String id, @Valid @RequestBody Dto.ResultRequest body,
                                     HttpServletRequest req) {
        return jobs.result(deviceId(req), id, body);
    }

    private static Long deviceId(HttpServletRequest req) {
        return (Long) req.getAttribute(GatewayAuthFilter.DEVICE_ID_ATTR);
    }
}
