package com.codevibe.smsgateway.repo;

import com.codevibe.smsgateway.domain.MessageTemplate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateRepository extends JpaRepository<MessageTemplate, Long> {

    Optional<MessageTemplate> findByClientIdAndName(Long clientId, String name);

    List<MessageTemplate> findByClientIdOrderByName(Long clientId);
}
