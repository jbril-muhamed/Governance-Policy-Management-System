package com.governance.kafka;

import com.governance.exception.KafkaPublishException;
import com.governance.model.event.PolicyEvent;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

import java.util.concurrent.ExecutionException;

/**
 * Spring component responsible for publishing {@link PolicyEvent} instances to the
 * {@code governance-events} Kafka topic.
 *
 * <p>The send is performed synchronously (blocking) via {@code Future.get()} so that
 * the calling {@code @Transactional} service method can treat a failed publish as a
 * hard error and roll back the database transaction before returning to the caller.</p>
 *
 * <p>Validates: Requirements 6.1, 6.2, 6.4</p>
 */
@Component
public class PolicyEventProducer {

    static final String TOPIC = "governance-events";

    private final KafkaTemplate<String, PolicyEvent> kafkaTemplate;

    public PolicyEventProducer(KafkaTemplate<String, PolicyEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    /**
     * Publishes {@code event} to the {@code governance-events} topic using the
     * policy's UUID as the message key.
     *
     * <p>The call blocks until the broker acknowledges the write. If the broker
     * rejects the message or the thread is interrupted, the exception is wrapped in
     * a {@link KafkaPublishException} and rethrown so that the enclosing transaction
     * rolls back.</p>
     *
     * @param event the event to publish; must not be {@code null}
     * @throws KafkaPublishException if the Kafka send fails or the thread is interrupted
     */
    public void publish(PolicyEvent event) {
        try {
            kafkaTemplate.send(TOPIC, event.getPolicyId().toString(), event).get();
        } catch (ExecutionException e) {
            throw new KafkaPublishException("Failed to publish event to Kafka topic: " + TOPIC, e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new KafkaPublishException("Kafka publish interrupted for topic: " + TOPIC, e);
        }
    }
}
