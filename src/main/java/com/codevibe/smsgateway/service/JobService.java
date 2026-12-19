package com.codevibe.smsgateway.service;

import com.codevibe.smsgateway.alert.AlertService;
import com.codevibe.smsgateway.api.ApiException;
import com.codevibe.smsgateway.api.Dto;
import com.codevibe.smsgateway.config.GatewayProperties;
import com.codevibe.smsgateway.domain.DeviceResult;
import com.codevibe.smsgateway.domain.MessageEvent;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.domain.SmsMessage;
import com.codevibe.smsgateway.repo.MessageEventRepository;
import com.codevibe.smsgateway.repo.MessageRepository;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** What the phone does with a job: fetch it, acknowledge it, report the result. All calls are safe to repeat. */
@Service
@RequiredArgsConstructor
public class JobService {

    private final MessageRepository messages;
    private final MessageEventRepository events;
    private final GatewayProperties props;
    private final AlertService alerts;

    @Transactional(readOnly = true)
    public Dto.JobView getJob(String id) {
        SmsMessage m = find(id);
        if (!m.getStatus().isActive() || !m.getExpiresAt().isAfter(Instant.now()) || m.getBody() == null) {
            throw new ApiException(HttpStatus.GONE, "JOB_EXPIRED", "Job is no longer sendable");
        }
        return new Dto.JobView(m.getId(), m.getDestination(), m.getBody(), m.getExpiresAt());
    }

    @Transactional
    public Dto.StatusResponse ack(Long deviceId, String id) {
        SmsMessage m = find(id);
        if (m.getStatus() == MessageStatus.QUEUED) {
            m.setStatus(MessageStatus.DISPATCHED);
            m.setDeviceId(deviceId);
            m.setDispatchedAt(Instant.now());
            events.save(MessageEvent.of(id, "DISPATCHED", null));
        }
        return new Dto.StatusResponse(m.getId(), m.getStatus());
    }

    @Transactional
    public Dto.StatusResponse result(Long deviceId, String id, Dto.ResultRequest req) {
        SmsMessage m = find(id);
        Instant now = Instant.now();
        MessageStatus current = m.getStatus();
        DeviceResult result = req.status();

        if (result == DeviceResult.SENT && current.isActive()) {
            m.setStatus(MessageStatus.SENT);
            m.setSentAt(now);
            events.save(MessageEvent.of(id, "SENT", null));
            alerts.recordOutcome(true, null);
        } else if (result == DeviceResult.DELIVERED && (current.isActive() || current == MessageStatus.SENT)) {
            m.setStatus(MessageStatus.DELIVERED);
            m.setDeliveredAt(now);
            if (m.getSentAt() == null) {
                m.setSentAt(now);
            }
            events.save(MessageEvent.of(id, "DELIVERED", null));
            alerts.recordOutcome(true, null);
        } else if (result == DeviceResult.FAILED && current.isActive()) {
            m.setFailureReason(req.reason());
            if (m.getAttempts() < props.maxAttempts() && m.getExpiresAt().isAfter(now)) {
                // Back to the queue; the scheduler pushes again after the ack timeout, which acts as a short pause.
                m.setStatus(MessageStatus.QUEUED);
                m.setLastPushAt(now);
                events.save(MessageEvent.of(id, "RETRY", req.reason()));
            } else {
                m.setStatus(MessageStatus.FAILED);
                events.save(MessageEvent.of(id, "FAILED", req.reason()));
                alerts.recordOutcome(false, req.reason());
            }
        }
        return new Dto.StatusResponse(m.getId(), m.getStatus());
    }

    private SmsMessage find(String id) {
        return messages.findById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "JOB_NOT_FOUND", "No such job"));
    }
}
