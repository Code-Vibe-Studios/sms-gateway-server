package com.codevibe.smsgateway.service;

import com.codevibe.smsgateway.alert.AlertService;
import com.codevibe.smsgateway.config.GatewayProperties;
import com.codevibe.smsgateway.domain.MessageEvent;
import com.codevibe.smsgateway.domain.MessageStatus;
import com.codevibe.smsgateway.domain.SmsMessage;
import com.codevibe.smsgateway.repo.DeviceRepository;
import com.codevibe.smsgateway.repo.MessageEventRepository;
import com.codevibe.smsgateway.repo.MessageRepository;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Everything time-driven: expiry, re-pushes, stuck jobs, body cleanup, offline alert. State lives in the database. */
@Slf4j
@Component
@RequiredArgsConstructor
public class DispatchScheduler {

    private static final List<MessageStatus> ACTIVE = List.of(MessageStatus.QUEUED, MessageStatus.DISPATCHED);
    private static final List<MessageStatus> FINAL =
            List.of(MessageStatus.SENT, MessageStatus.DELIVERED, MessageStatus.FAILED, MessageStatus.EXPIRED);
    private static final int OFFLINE_ALERT_SECONDS = 300;

    private final MessageRepository messages;
    private final MessageEventRepository events;
    private final DeviceRepository devices;
    private final DispatchService dispatch;
    private final GatewayProperties props;
    private final AlertService alerts;
    private final AtomicBoolean offlineAlerted = new AtomicBoolean(false);

    @Scheduled(fixedDelayString = "${gateway.scheduler-delay-ms:5000}")
    @Transactional
    public void tick() {
        Instant now = Instant.now();
        expire(now);
        requeueStuck(now);
        repush(now);
        purgeBodies(now);
        checkDevice(now);
    }

    private void expire(Instant now) {
        for (SmsMessage m : messages.findByStatusInAndExpiresAtBefore(ACTIVE, now)) {
            m.setStatus(MessageStatus.EXPIRED);
            events.save(MessageEvent.of(m.getId(), "EXPIRED", null));
        }
    }

    /** The phone acknowledged but never reported a result. */
    private void requeueStuck(Instant now) {
        for (SmsMessage m : messages.findByStatusAndDispatchedAtBefore(
                MessageStatus.DISPATCHED, now.minusSeconds(props.dispatchedTimeoutSeconds()))) {
            if (m.getAttempts() < props.maxAttempts()) {
                m.setStatus(MessageStatus.QUEUED);
                m.setLastPushAt(null);
                events.save(MessageEvent.of(m.getId(), "REQUEUED", "no result from phone"));
            } else {
                fail(m, "NO_RESULT");
            }
        }
    }

    /** Queued and not acknowledged in time: push again, or give up after the last attempt. */
    private void repush(Instant now) {
        for (SmsMessage m : messages.findDueForPush(MessageStatus.QUEUED, now.minusSeconds(props.ackTimeoutSeconds()))) {
            if (m.getAttempts() >= props.maxAttempts()) {
                fail(m, "DEVICE_UNREACHABLE");
            } else {
                dispatch.push(m);
            }
        }
    }

    private void purgeBodies(Instant now) {
        for (SmsMessage m : messages.findByStatusInAndBodyIsNotNullAndCreatedAtBefore(
                FINAL, now.minusSeconds(props.bodyRetentionSeconds()))) {
            m.setBody(null);
        }
    }

    private void checkDevice(Instant now) {
        boolean online = devices.findFirstByLastHeartbeatAfterOrderByLastHeartbeatDesc(
                now.minusSeconds(OFFLINE_ALERT_SECONDS)).isPresent();
        if (!online && offlineAlerted.compareAndSet(false, true)) {
            alerts.alert("SMS gateway: phone is offline",
                    "No phone has checked in for " + OFFLINE_ALERT_SECONDS + " seconds. New OTPs are being rejected "
                            + "with DEVICE_OFFLINE. Check that the phone is on, charged and online.");
        } else if (online && offlineAlerted.compareAndSet(true, false)) {
            alerts.info("SMS gateway: phone is back online", "The phone is checking in again.");
        }
    }

    private void fail(SmsMessage m, String reason) {
        m.setStatus(MessageStatus.FAILED);
        m.setFailureReason(reason);
        events.save(MessageEvent.of(m.getId(), "FAILED", reason));
        alerts.recordOutcome(false, reason);
    }
}
