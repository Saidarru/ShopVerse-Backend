package com.shopverse.paymentservice.service;

import com.shopverse.paymentservice.entity.PaymentOutbox;
import com.shopverse.paymentservice.repository.PaymentOutboxRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpRequestInterceptor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:payment_outbox_ctx_db;MODE=MSSQLServer;CASE_INSENSITIVE_IDENTIFIERS=TRUE",
        "app.payment.outbox.enabled=true",
        "app.payment.outbox.poll-interval-ms=600000"
})
@ActiveProfiles("test")
class PaymentOutboxWorkerSpringContextTest {

    @Autowired
    private ApplicationContext applicationContext;

    @Autowired
    private PaymentOutboxWorker paymentOutboxWorker;

    @Autowired
    private PaymentOutboxRepository outboxRepository;

    @Autowired
    private RestTemplate restTemplate;

    @Test
    @DisplayName("Spring instantiates paymentOutboxWorker bean via constructor injection when outbox is enabled")
    void paymentOutboxWorkerBeanInitializesInSpringContext() {
        assertThat(applicationContext.containsBean("paymentOutboxWorker")).isTrue();
        PaymentOutboxWorker worker = applicationContext.getBean(PaymentOutboxWorker.class);
        assertThat(worker).isNotNull();
        assertThat(worker.processPendingBatch()).isZero();
    }

    @Test
    @DisplayName("PaymentOutboxWorker claims and dispatches persisted outbox record through real JPA repository transaction")
    void paymentOutboxWorkerClaimsAndDispatchesPersistedRecord() {
        PaymentOutbox saved = outboxRepository.save(PaymentOutbox.create(
                "ORD-CTX-CLAIM-1",
                "PAYMENT_RESULT",
                "{\"orderNumber\":\"ORD-CTX-CLAIM-1\",\"paymentId\":\"PAY-CTX-1\",\"status\":\"SUCCESS\"}"
        ));
        ClientHttpRequestFactory originalRequestFactory = restTemplate.getRequestFactory();
        List<ClientHttpRequestInterceptor> originalInterceptors = new ArrayList<>(restTemplate.getInterceptors());
        MockRestServiceServer mockServer = null;
        try {
            mockServer = MockRestServiceServer.bindTo(restTemplate).build();
            mockServer.expect(requestTo("http://localhost:8084/api/v1/orders/ORD-CTX-CLAIM-1/payment-callback"))
                    .andExpect(method(HttpMethod.POST))
                    .andRespond(withSuccess("OK", MediaType.TEXT_PLAIN));

            int dispatched = paymentOutboxWorker.processPendingBatch();

            mockServer.verify();
            assertThat(dispatched).isEqualTo(1);
            PaymentOutbox updated = outboxRepository.findById(saved.getId()).orElseThrow();
            assertThat(updated.getStatus()).isEqualTo("SENT");
            assertThat(updated.getPublishedAt()).isNotNull();
        } finally {
            if (mockServer != null) {
                mockServer.reset();
            }
            restTemplate.setRequestFactory(originalRequestFactory);
            restTemplate.setInterceptors(originalInterceptors);
            outboxRepository.deleteById(saved.getId());
        }
    }
}
