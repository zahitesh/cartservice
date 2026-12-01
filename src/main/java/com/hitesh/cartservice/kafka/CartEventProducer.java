package com.hitesh.cartservice.kafka;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
public class CartEventProducer {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;
    private final String cartEventsTopic;

    public CartEventProducer(
            KafkaTemplate<String, String> kafkaTemplate,
            ObjectMapper objectMapper,
            @Value("${app.kafka.topics.cart-events:cart.events}") String cartEventsTopic
    ) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.cartEventsTopic = cartEventsTopic;
    }

    public void publish(CartEvent event) {
        try {
            String json = objectMapper.writeValueAsString(event);
            kafkaTemplate.send(cartEventsTopic, event.userId(), json).whenComplete((res, ex) -> {
                if (ex != null) {
                    log.warn("Failed to publish cart event type={} userId={}: {}",
                            event.eventType(), event.userId(), ex.getMessage());
                } else {
                    log.info("Published cart event type={} userId={} to topic={}",
                            event.eventType(), event.userId(), cartEventsTopic);
                }
            });
        } catch (Exception ex) {
            log.warn("Error serializing cart event: {}", ex.getMessage());
        }
    }
}
