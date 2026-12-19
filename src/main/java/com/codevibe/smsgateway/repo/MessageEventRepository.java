package com.codevibe.smsgateway.repo;

import com.codevibe.smsgateway.domain.MessageEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MessageEventRepository extends JpaRepository<MessageEvent, Long> {
}
