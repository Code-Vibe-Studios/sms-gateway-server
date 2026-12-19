package com.codevibe.smsgateway.service;

import com.codevibe.smsgateway.api.ApiException;
import com.codevibe.smsgateway.api.Dto;
import com.codevibe.smsgateway.domain.Device;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.repo.DeviceRepository;
import com.codevibe.smsgateway.repo.MessageRepository;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class DeviceService {

    private final DeviceRepository devices;
    private final MessageRepository messages;

    @Transactional
    public void register(Long deviceId, String fcmToken) {
        Device d = load(deviceId);
        d.setFcmToken(fcmToken);
        d.setLastHeartbeat(Instant.now());
    }

    /** Records the phone's health and returns queued messages it may have missed a push for. */
    @Transactional
    public List<String> heartbeat(Long deviceId, Dto.HeartbeatRequest req) {
        Device d = load(deviceId);
        Instant now = Instant.now();
        d.setLastHeartbeat(now);
        if (req != null) {
            d.setBatteryPercent(req.batteryPercent());
            d.setCharging(req.charging());
            d.setSignalLevel(req.signalLevel());
            d.setSimState(req.simState());
        }
        return messages.findPendingIds(MessageStatus.QUEUED, now, deviceId);
    }

    private Device load(Long id) {
        return devices.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_DEVICE_CREDENTIALS", "Unknown device"));
    }
}
