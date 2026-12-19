package com.codevibe.smsgateway.api;

import com.codevibe.smsgateway.config.GatewayProperties;
import com.codevibe.smsgateway.domain.Device;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.repo.DeviceRepository;
import com.codevibe.smsgateway.repo.MessageRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public. Safe to expose to an uptime monitor: it shows no numbers, keys or message text. */
@RestController
@RequiredArgsConstructor
public class HealthController {

    private final DeviceRepository devices;
    private final MessageRepository messages;
    private final GatewayProperties props;

    @GetMapping("/health")
    public Dto.HealthView health() {
        Instant last = devices.findFirstByLastHeartbeatIsNotNullOrderByLastHeartbeatDesc()
                .map(Device::getLastHeartbeat).orElse(null);
        boolean online = last != null && last.isAfter(Instant.now().minusSeconds(props.deviceOfflineSeconds()));
        long queued = messages.countByStatusIn(List.of(MessageStatus.QUEUED, MessageStatus.DISPATCHED));
        return new Dto.HealthView("ok", online, last, queued);
    }
}
