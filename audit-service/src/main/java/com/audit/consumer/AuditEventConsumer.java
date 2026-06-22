package com.audit.consumer;

import com.audit.model.PolicyEvent;
import com.audit.service.AuditRecordService;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/**
 * Kafka listener that consumes policy events from the {@code governance-events} topic
 * and delegates valid events to {@link AuditRecordService} for persistence.
 *
 * <p>Uses {@code ErrorHandlingDeserializer} as the value deserializer (configured in
 * {@code application.yml}). When deserialization fails, the wrapped deserializer captures
 * the error and sets the record value to {@code null} rather than throwing — this consumer
 * checks for {@code null} and logs the raw record at ERROR level before returning without
 * persisting anything.</p>
 *
 * <p>Validates: Requirement 7.1, 7.3, 7.4</p>
 */
@Component
public class AuditEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(AuditEventConsumer.class);

    private final AuditRecordService auditRecordService;

    public AuditEventConsumer(AuditRecordService auditRecordService) {
        this.auditRecordService = auditRecordService;
    }

    /**
     * Listens on the {@code governance-events} topic and processes incoming policy events.
     *
     * <p>If the deserialized value is {@code null} (indicating a deserialization failure
     * captured by {@code ErrorHandlingDeserializer}), the raw record is logged at ERROR
     * level and the method returns without persisting anything. For valid {@link PolicyEvent}
     * payloads, the event is delegated to {@link AuditRecordService#save(PolicyEvent)}.</p>
     *
     * @param record the Kafka consumer record providing access to both the deserialized value
     *               and the raw record metadata for error logging
     */
    @KafkaListener(topics = "governance-events", groupId = "audit-service-group")
    public void consume(ConsumerRecord<String, PolicyEvent> record) {
        PolicyEvent event = record.value();

        if (event == null) {
            log.error(
                "Failed to deserialize Kafka record — skipping. "
                    + "topic={}, partition={}, offset={}, key={}",
                record.topic(),
                record.partition(),
                record.offset(),
                record.key()
            );
            return;
        }

        auditRecordService.save(event);
    }
}
