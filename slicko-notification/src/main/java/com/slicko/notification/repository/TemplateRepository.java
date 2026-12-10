package com.slicko.notification.repository;

import com.slicko.notification.entity.NotificationTemplate;
import com.slicko.notification.enums.Channel;
import com.slicko.notification.enums.RecipientType;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TemplateRepository extends JpaRepository<NotificationTemplate, Long> {
    /** The single active template for an event, channel, audience and locale. */
    Optional<NotificationTemplate> findByEventTypeAndChannelAndRecipientTypeAndLocaleAndActiveTrue(
            String eventType, Channel channel, RecipientType recipientType, String locale);
    Optional<NotificationTemplate> findFirstByTemplateCodeOrderByVersionDesc(String templateCode);
    Page<NotificationTemplate> findAllByOrderByTemplateCodeAscVersionDesc(Pageable pageable);
}
