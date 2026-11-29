package com.shopverse.orderservice.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:order_outbox_ctx_db;MODE=MSSQLServer;CASE_INSENSITIVE_IDENTIFIERS=TRUE",
        "app.outbox.enabled=true",
        "app.outbox.poll-interval-ms=600000",
        "app.outbox.initial-delay-ms=600000",
        "app.kafka.enabled=false"
})
@ActiveProfiles("test")
class OrderOutboxPublisherWorkerSpringContextTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private OrderOutboxPublisherWorker orderOutboxPublisherWorker;

    @Test
    @DisplayName("Spring instantiates orderOutboxPublisherWorker bean via constructor injection when outbox is enabled")
    void orderOutboxPublisherWorkerBeanInitializesInSpringContext() {
        assertThat(applicationContext.containsBean("orderOutboxPublisherWorker")).isTrue();
        OrderOutboxPublisherWorker worker = applicationContext.getBean(OrderOutboxPublisherWorker.class);
        assertThat(worker).isNotNull();
        assertThat(worker).isSameAs(orderOutboxPublisherWorker);

        // Verify exactly one bean is registered (no duplicate beans)
        assertThat(applicationContext.getBeansOfType(OrderOutboxPublisherWorker.class)).hasSize(1);
    }

    @Test
    @DisplayName("OrderOutboxPublisherWorker executes processOutbox cycle safely without exceptions")
    void orderOutboxPublisherWorkerProcessOutboxRunsSafely() {
        // Runs scheduled method directly to verify no runtime injection or state exceptions
        orderOutboxPublisherWorker.processOutbox();
    }
}
