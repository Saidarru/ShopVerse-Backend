package com.shopverse.paymentservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.shopverse.paymentservice.client.OrderServiceClient;
import com.shopverse.paymentservice.client.dto.InternalOrderDto;
import com.shopverse.paymentservice.dto.InternalRefundRequest;
import com.shopverse.paymentservice.dto.PaymentResponse;
import com.shopverse.paymentservice.dto.ProcessPaymentRequest;
import com.shopverse.paymentservice.dto.RefundRequest;
import com.shopverse.paymentservice.dto.VerifyPaymentRequest;
import com.shopverse.paymentservice.entity.Payment;
import com.shopverse.paymentservice.entity.PaymentStatus;
import com.shopverse.paymentservice.entity.PaymentWebhookEvent;
import com.shopverse.paymentservice.exception.PaymentAccessDeniedException;
import com.shopverse.paymentservice.exception.PaymentConflictException;
import com.shopverse.paymentservice.exception.PaymentDeclinedException;
import com.shopverse.paymentservice.exception.PaymentNotFoundException;
import com.shopverse.paymentservice.provider.ChargeCommand;
import com.shopverse.paymentservice.provider.PaymentProvider;
import com.shopverse.paymentservice.provider.PaymentProviderResult;
import com.shopverse.paymentservice.provider.PaymentSessionResult;
import com.shopverse.paymentservice.provider.RefundCommand;
import com.shopverse.paymentservice.provider.SessionCreateCommand;
import com.shopverse.paymentservice.repository.PaymentRepository;
import com.shopverse.paymentservice.repository.PaymentWebhookEventRepository;
import com.shopverse.paymentservice.util.RazorpaySignatureUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class PaymentServiceImpl implements PaymentService {

    private static final Logger log = LoggerFactory.getLogger(PaymentServiceImpl.class);

    private final PaymentRepository paymentRepository;
    private final PaymentProvider paymentProvider;
    private final OrderServiceClient orderServiceClient;
    private final PaymentOutboxService outboxService;
    private final PaymentWebhookEventRepository webhookEventRepository;
    private final ObjectMapper objectMapper;
    private final String providerType;
    private final AdminAuditLogService adminAuditLogService;

    public PaymentServiceImpl(PaymentRepository paymentRepository, PaymentProvider paymentProvider) {
        this(paymentRepository, paymentProvider, null, null, null, new ObjectMapper(), "mock", null);
    }

    public PaymentServiceImpl(
            PaymentRepository paymentRepository,
            PaymentProvider paymentProvider,
            OrderServiceClient orderServiceClient) {
        this(paymentRepository, paymentProvider, orderServiceClient, null, null, new ObjectMapper(), "mock", null);
    }

    public PaymentServiceImpl(
            PaymentRepository paymentRepository,
            PaymentProvider paymentProvider,
            PaymentOutboxService outboxService,
            PaymentWebhookEventRepository webhookEventRepository,
            ObjectMapper objectMapper,
            String providerType) {
        this(paymentRepository, paymentProvider, null, outboxService, webhookEventRepository, objectMapper, providerType, null);
    }

    public PaymentServiceImpl(
            PaymentRepository paymentRepository,
            PaymentProvider paymentProvider,
            OrderServiceClient orderServiceClient,
            PaymentOutboxService outboxService,
            PaymentWebhookEventRepository webhookEventRepository,
            ObjectMapper objectMapper,
            String providerType) {
        this(paymentRepository, paymentProvider, orderServiceClient, outboxService, webhookEventRepository, objectMapper, providerType, null);
    }

    @Autowired
    public PaymentServiceImpl(
            PaymentRepository paymentRepository,
            PaymentProvider paymentProvider,
            @Autowired(required = false) OrderServiceClient orderServiceClient,
            @Autowired(required = false) PaymentOutboxService outboxService,
            @Autowired(required = false) PaymentWebhookEventRepository webhookEventRepository,
            ObjectMapper objectMapper,
            @Value("${app.payment.provider:mock}") String providerType,
            @Autowired(required = false) AdminAuditLogService adminAuditLogService) {
        this.paymentRepository = paymentRepository;
        this.paymentProvider = paymentProvider;
        this.orderServiceClient = orderServiceClient;
        this.outboxService = outboxService;
        this.webhookEventRepository = webhookEventRepository;
        this.objectMapper = objectMapper;
        this.providerType = providerType;
        this.adminAuditLogService = adminAuditLogService;
    }

    @Override
    @Transactional
    public PaymentResponse processPayment(
            String idempotencyKey,
            ProcessPaymentRequest request,
            Long authenticatedUserId,
            boolean isAdmin,
            String outcomeOverride) {
        return processPayment(idempotencyKey, request, authenticatedUserId, isAdmin, outcomeOverride, null);
    }

    @Override
    @Transactional
    public PaymentResponse processPayment(
            String idempotencyKey,
            ProcessPaymentRequest request,
            Long authenticatedUserId,
            boolean isAdmin,
            String outcomeOverride,
            String customerJwt) {

        log.info("Processing payment for orderNumber={}, amount={} {}, idempotencyKey={}",
                request.orderNumber(), request.amount(), request.currency(), idempotencyKey);

        // 1. Initial ownership validation: fail closed if authenticated identity cannot be established
        if (authenticatedUserId == null) {
            log.warn("Access denied: Authenticated user ID could not be determined from security context");
            throw new PaymentAccessDeniedException("Authenticated user ID could not be determined from security context");
        }
        if (request.userId() != null && !authenticatedUserId.equals(request.userId())) {
            log.warn("Access denied: Authenticated user {} attempted payment for user {}", authenticatedUserId, request.userId());
            throw new PaymentAccessDeniedException("Authenticated user does not own order " + request.orderNumber());
        }

        // 2. Enforce idempotency: check if idempotencyKey or orderNumber already exists
        Optional<Payment> existingByIdempotency = paymentRepository.findByIdempotencyKey(idempotencyKey);
        if (existingByIdempotency.isPresent()) {
            Payment existing = existingByIdempotency.get();
            if (!existing.getOrderNumber().equals(request.orderNumber()) ||
                    (request.amount() != null && existing.getAmount().compareTo(request.amount()) != 0)) {
                log.warn("Idempotency conflict: key {} used with different payload", idempotencyKey);
                throw new PaymentConflictException("Idempotency key '" + idempotencyKey + "' already used with different parameters");
            }
            // If existing payment is in UNKNOWN status, attempt status inquiry with provider before returning
            if (existing.getStatus() == PaymentStatus.UNKNOWN) {
                try {
                    com.shopverse.paymentservice.provider.PaymentStatusResult statusResult =
                            paymentProvider.fetchPaymentStatus(existing.getGatewayOrderId(), existing.getGatewayPaymentId());
                    if (statusResult != null && (statusResult.status() == PaymentStatus.SUCCESS || statusResult.status() == PaymentStatus.DECLINED)) {
                        Payment latest = (existing.getId() != null)
                                ? paymentRepository.findById(existing.getId()).orElse(existing)
                                : paymentRepository.findByPaymentId(existing.getPaymentId()).orElse(existing);
                        if (latest.getStatus() == PaymentStatus.UNKNOWN) {
                            if (statusResult.status() == PaymentStatus.SUCCESS) {
                                latest.markSuccess(statusResult.gatewayPaymentId());
                            } else {
                                latest.markDeclined(statusResult.failureReason());
                            }
                            Payment saved = paymentRepository.saveAndFlush(latest);
                            if (saved != null) {
                                existing = saved;
                            }
                            if (outboxService != null) {
                                outboxService.scheduleNotification(
                                        existing.getOrderNumber(),
                                        existing.getStatus(),
                                        existing.getPaymentId(),
                                        existing.getProviderTransactionId(),
                                        existing.getFailureReason(),
                                        existing.getAmount(),
                                        existing.getCurrency()
                                );
                            }
                        } else {
                            existing = latest;
                        }
                    }
                } catch (Exception ex) {
                    log.warn("Status inquiry during idempotent replay failed for payment {}: {}",
                            existing != null ? existing.getPaymentId() : idempotencyKey, ex.getMessage());
                }
            }
            log.info("Idempotent replay detected for payment key {}. Returning existing payment status {}.",
                    idempotencyKey, existing.getStatus());
            return PaymentResponse.fromEntity(existing);
        }

        Optional<Payment> existingByOrder = paymentRepository.findByOrderNumber(request.orderNumber());
        if (existingByOrder.isPresent()) {
            Payment existing = existingByOrder.get();
            if (existing.getIdempotencyKey().equals(idempotencyKey)) {
                return PaymentResponse.fromEntity(existing);
            }
            log.warn("Order {} already has an existing payment under key {}", request.orderNumber(), existing.getIdempotencyKey());
            throw new PaymentConflictException("Order " + request.orderNumber() + " already has an associated payment record: " + existing.getPaymentId());
        }

        // 3. Authoritative order validation via OrderServiceClient
        InternalOrderDto orderDto = null;
        if (orderServiceClient != null) {
            orderDto = orderServiceClient.getOrderDetails(request.orderNumber(), customerJwt);
        }

        Long authoritativeOwnerId;
        java.math.BigDecimal authoritativeAmount;
        String authoritativeCurrency;

        if (orderDto != null) {
            // Check ownership against order: order owner must match authenticated caller
            if (!authenticatedUserId.equals(orderDto.userId())) {
                log.warn("Access denied: Authenticated user {} does not own order {} (owner: {})",
                        authenticatedUserId, request.orderNumber(), orderDto.userId());
                throw new PaymentAccessDeniedException("Authenticated user does not own order " + request.orderNumber());
            }

            // Check request.userId if supplied
            if (request.userId() != null && !request.userId().equals(orderDto.userId())) {
                log.warn("Access denied: Request user {} does not match order owner {}", request.userId(), orderDto.userId());
                throw new PaymentAccessDeniedException("Authenticated user does not own order " + request.orderNumber());
            }

            // Check order status: must be PENDING_PAYMENT
            if (!"PENDING_PAYMENT".equalsIgnoreCase(orderDto.status())) {
                log.warn("Payment conflict: order {} is in status {} (must be PENDING_PAYMENT)",
                        request.orderNumber(), orderDto.status());
                throw new PaymentConflictException("Order " + request.orderNumber() + " is not eligible for payment (current status: " + orderDto.status() + ")");
            }

            // Check payment deadline
            if (orderDto.paymentDeadline() != null && LocalDateTime.now().isAfter(orderDto.paymentDeadline())) {
                log.warn("Payment conflict: payment deadline for order {} expired at {}",
                        request.orderNumber(), orderDto.paymentDeadline());
                throw new PaymentConflictException("Payment deadline for order " + request.orderNumber() + " has expired");
            }

            // Verify amount if provided in request
            if (request.amount() != null && request.amount().compareTo(orderDto.totalAmount()) != 0) {
                log.warn("Amount tampering detected for order {}: requested {}, authoritative {}",
                        request.orderNumber(), request.amount(), orderDto.totalAmount());
                throw new PaymentConflictException("Payment amount " + request.amount() + " does not match order total " + orderDto.totalAmount());
            }

            // Verify currency if provided in request
            if (request.currency() != null && orderDto.currency() != null && !request.currency().trim().equalsIgnoreCase(orderDto.currency().trim())) {
                log.warn("Currency mismatch detected for order {}: requested {}, authoritative {}",
                        request.orderNumber(), request.currency(), orderDto.currency());
                throw new PaymentConflictException("Payment currency " + request.currency() + " does not match order currency " + orderDto.currency());
            }

            authoritativeOwnerId = orderDto.userId();
            authoritativeAmount = orderDto.totalAmount();
            authoritativeCurrency = orderDto.currency() != null ? orderDto.currency() : "USD";
        } else {
            // Fallback when orderServiceClient is null (e.g. mock tests)
            if (request.userId() != null && !authenticatedUserId.equals(request.userId())) {
                log.warn("Access denied: Authenticated user {} attempted payment for user {}", authenticatedUserId, request.userId());
                throw new PaymentAccessDeniedException("Authenticated user does not own order " + request.orderNumber());
            }
            authoritativeOwnerId = authenticatedUserId;
            authoritativeAmount = request.amount();
            authoritativeCurrency = request.currency() != null ? request.currency() : "USD";
        }

        String paymentId = "PAY-" + System.currentTimeMillis() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();

        // Validate client requested paymentMethod against configured provider to prevent silent fallback
        if ("RAZORPAY".equalsIgnoreCase(request.paymentMethod()) && !"razorpay".equalsIgnoreCase(this.providerType)) {
            log.warn("Payment rejected: Client requested RAZORPAY but server provider is configured as '{}'", this.providerType);
            throw new PaymentConflictException("Razorpay payment provider is not enabled on this instance. Active provider is: " + this.providerType);
        }
        if (("MOCK_CARD".equalsIgnoreCase(request.paymentMethod()) || "MOCK".equalsIgnoreCase(request.paymentMethod()))
                && !"mock".equalsIgnoreCase(this.providerType)) {
            log.warn("Payment rejected: Client requested MOCK payment but server provider is configured as '{}'", this.providerType);
            throw new PaymentConflictException("Mock payment is disabled on this instance. Active provider is: " + this.providerType);
        }

        // 4. Provider branching: Razorpay session vs Mock direct charge
        if ("razorpay".equalsIgnoreCase(this.providerType)) {
            SessionCreateCommand sessionCmd = new SessionCreateCommand(
                    request.orderNumber(),
                    authoritativeAmount,
                    authoritativeCurrency,
                    authoritativeOwnerId,
                    null,
                    idempotencyKey
            );
            PaymentSessionResult sessionResult = paymentProvider.createSession(sessionCmd);
            if (!sessionResult.isSuccess()) {
                log.error("Failed to create Razorpay session for order {}: {}", request.orderNumber(), sessionResult.failureReason());
                throw new PaymentDeclinedException("Failed to initialize Razorpay payment: " + sessionResult.failureReason());
            }

            Payment payment = Payment.create(
                    paymentId,
                    request.orderNumber(),
                    authoritativeOwnerId,
                    authoritativeAmount,
                    authoritativeCurrency,
                    request.paymentMethod() != null ? request.paymentMethod() : "RAZORPAY",
                    idempotencyKey,
                    PaymentStatus.CREATED,
                    sessionResult.gatewayOrderId(),
                    sessionResult.paymentDeadline()
            );

            try {
                Payment saved = paymentRepository.saveAndFlush(payment);
                log.info("Razorpay payment session {} created for order {}", saved.getPaymentId(), saved.getOrderNumber());
                return PaymentResponse.fromEntity(saved);
            } catch (DataIntegrityViolationException ex) {
                return paymentRepository.findByIdempotencyKey(idempotencyKey)
                        .or(() -> paymentRepository.findByOrderNumber(request.orderNumber()))
                        .map(PaymentResponse::fromEntity)
                        .orElseThrow(() -> ex);
            }
        }

        // Mock payment flow
        LocalDateTime mockDeadline = (orderDto != null && orderDto.paymentDeadline() != null)
                ? orderDto.paymentDeadline()
                : LocalDateTime.now().plusMinutes(15);
        Payment payment = Payment.create(
                paymentId,
                request.orderNumber(),
                authoritativeOwnerId,
                authoritativeAmount,
                authoritativeCurrency,
                request.paymentMethod() != null ? request.paymentMethod() : "MOCK_CARD",
                idempotencyKey,
                PaymentStatus.PENDING,
                null,
                mockDeadline
        );

        ChargeCommand command = new ChargeCommand(
                request.orderNumber(),
                authoritativeAmount,
                authoritativeCurrency,
                payment.getPaymentMethod(),
                outcomeOverride
        );
        PaymentProviderResult result = paymentProvider.charge(command);

        if (result.status() == PaymentStatus.SUCCESS) {
            payment.markSuccess(result.providerTransactionId());
        } else if (result.status() == PaymentStatus.DECLINED) {
            payment.markDeclined(result.failureReason());
        } else {
            payment.markUnknown(result.failureReason());
        }

        try {
            Payment saved = paymentRepository.saveAndFlush(payment);
            log.info("Payment record {} saved with status {} for order {}", saved.getPaymentId(), saved.getStatus(), saved.getOrderNumber());
            if (outboxService != null) {
                outboxService.scheduleNotification(
                        saved.getOrderNumber(),
                        saved.getStatus(),
                        saved.getPaymentId(),
                        saved.getProviderTransactionId(),
                        saved.getFailureReason(),
                        saved.getAmount(),
                        saved.getCurrency()
                );
            }
            return PaymentResponse.fromEntity(saved);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Concurrent duplicate payment insert for key {} / order {}: {}", idempotencyKey, request.orderNumber(), ex.getMessage());
            return paymentRepository.findByIdempotencyKey(idempotencyKey)
                    .or(() -> paymentRepository.findByOrderNumber(request.orderNumber()))
                    .map(PaymentResponse::fromEntity)
                    .orElseThrow(() -> ex);
        }
    }

    @Override
    @Transactional
    public PaymentResponse verifyPayment(VerifyPaymentRequest request, Long authenticatedUserId, boolean isAdmin) {
        log.info("Verifying frontend payment for orderNumber={}, gatewayOrderId={}",
                request.orderNumber(), request.gatewayOrderId());

        // 1. Authenticated customer access validation
        if (!isAdmin && authenticatedUserId == null) {
            log.warn("Access denied: missing authenticated user ID in security context");
            throw new PaymentAccessDeniedException("Authenticated user ID could not be determined from security context");
        }

        // 2. Load the persisted payment using paymentId, gatewayOrderId, or orderNumber
        Optional<Payment> paymentOpt = Optional.empty();
        if (request.paymentId() != null && !request.paymentId().isBlank()) {
            paymentOpt = paymentRepository.findByPaymentId(request.paymentId().trim());
        }
        if (paymentOpt.isEmpty() && request.gatewayOrderId() != null && !request.gatewayOrderId().isBlank()) {
            paymentOpt = paymentRepository.findByGatewayOrderId(request.gatewayOrderId().trim());
        }
        if (paymentOpt.isEmpty() && request.orderNumber() != null && !request.orderNumber().isBlank()) {
            paymentOpt = paymentRepository.findByOrderNumber(request.orderNumber().trim());
        }

        Payment payment = paymentOpt.orElseThrow(() -> new PaymentNotFoundException(
                "Payment record not found for verification"));

        // 3. Verify that the authenticated user owns the payment (ADMIN access allowed per policy)
        if (!isAdmin && !authenticatedUserId.equals(payment.getUserId())) {
            log.warn("Access denied: Authenticated user {} does not own payment {} (owner: {})",
                    authenticatedUserId, payment.getPaymentId(), payment.getUserId());
            throw new PaymentAccessDeniedException("Authenticated user does not have permission to verify this payment");
        }

        // 4. Verify supplied orderNumber matches persisted order_number
        if (request.orderNumber() != null && !request.orderNumber().isBlank()) {
            if (!payment.getOrderNumber().equals(request.orderNumber().trim())) {
                log.warn("Security violation: Order number mismatch. Persisted={}, Supplied={}",
                        payment.getOrderNumber(), request.orderNumber());
                throw new PaymentConflictException("Supplied orderNumber does not match persisted payment record");
            }
        }

        // 5. Verify supplied Razorpay gateway order ID matches persisted gateway_order_id
        if (payment.getGatewayOrderId() != null && !payment.getGatewayOrderId().isBlank()) {
            if (!payment.getGatewayOrderId().equals(request.gatewayOrderId().trim())) {
                log.warn("Security violation: Gateway order ID mismatch for payment {}. Persisted={}, Supplied={}",
                        payment.getPaymentId(), payment.getGatewayOrderId(), request.gatewayOrderId());
                throw new PaymentConflictException("Supplied gateway order ID does not match persisted payment record");
            }
        } else {
            payment.setGatewayOrderId(request.gatewayOrderId().trim());
        }

        // 6. Validate expected amount and currency if supplied
        if (request.amount() != null) {
            if (payment.getAmount().compareTo(request.amount()) != 0) {
                log.warn("Payment amount mismatch: persisted={}, supplied={}", payment.getAmount(), request.amount());
                throw new PaymentConflictException("Supplied amount does not match persisted payment amount");
            }
        }
        if (request.currency() != null && !request.currency().isBlank()) {
            if (!payment.getCurrency().equalsIgnoreCase(request.currency().trim())) {
                log.warn("Payment currency mismatch: persisted={}, supplied={}", payment.getCurrency(), request.currency());
                throw new PaymentConflictException("Supplied currency does not match persisted payment currency");
            }
        }

        // 7. Check for already terminal SUCCESS payment (idempotent response)
        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            log.info("Payment for order {} is already in terminal SUCCESS state. Returning idempotent response.", payment.getOrderNumber());
            return PaymentResponse.fromEntity(payment);
        }

        // 8. Validate signature is present and not malformed
        String signature = request.gatewaySignature() != null ? request.gatewaySignature().trim() : "";
        if (signature.isBlank()) {
            throw new PaymentDeclinedException("Payment verification failed: missing signature");
        }

        // 9. Cryptographically verify signature using server-side secret and persisted payment identifiers
        // Never accept frontend-reported status! Verification strictly depends on paymentProvider.verifyPaymentSignature.
        boolean valid = paymentProvider.verifyPaymentSignature(
                request.gatewayOrderId().trim(),
                request.gatewayPaymentId().trim(),
                signature
        );

        if (!valid) {
            log.warn("Payment signature verification FAILED for order {}", payment.getOrderNumber());
            payment.markDeclined("Invalid Razorpay payment signature");
            paymentRepository.save(payment);
            if (outboxService != null) {
                outboxService.scheduleNotification(
                        payment.getOrderNumber(),
                        PaymentStatus.DECLINED,
                        payment.getPaymentId(),
                        request.gatewayPaymentId().trim(),
                        "Invalid payment signature",
                        payment.getAmount(),
                        payment.getCurrency()
                );
            }
            throw new PaymentDeclinedException("Payment verification failed: invalid signature");
        }

        // 10. Valid signature -> transition to SUCCESS and schedule outbox notification
        return applyPaymentResult(
                payment.getOrderNumber(),
                request.gatewayOrderId().trim(),
                request.gatewayPaymentId().trim(),
                PaymentStatus.SUCCESS,
                null
        );
    }

    @Override
    @Transactional
    public PaymentResponse applyPaymentResult(
            String orderNumber,
            String gatewayOrderId,
            String gatewayPaymentId,
            PaymentStatus status,
            String failureReason) {

        Optional<Payment> paymentOpt = Optional.empty();
        if (orderNumber != null && !orderNumber.isBlank()) {
            paymentOpt = paymentRepository.findByOrderNumber(orderNumber);
        }
        if (paymentOpt.isEmpty() && gatewayOrderId != null && !gatewayOrderId.isBlank()) {
            paymentOpt = paymentRepository.findByGatewayOrderId(gatewayOrderId);
        }
        if (paymentOpt.isEmpty() && gatewayPaymentId != null && !gatewayPaymentId.isBlank()) {
            paymentOpt = paymentRepository.findByGatewayPaymentId(gatewayPaymentId);
        }

        if (paymentOpt.isEmpty()) {
            log.warn("Cannot apply payment result {}: record not found for order={}, gatewayOrder={}",
                    status, orderNumber, gatewayOrderId);
            return null;
        }

        Payment payment = paymentOpt.get();

        // 1. Validate gateway identifiers if already bound to the payment
        if (payment.getGatewayOrderId() != null && gatewayOrderId != null && !gatewayOrderId.isBlank()
                && !payment.getGatewayOrderId().equals(gatewayOrderId.trim())) {
            log.warn("Gateway order ID mismatch for payment {}: expected {} but got {}",
                    payment.getPaymentId(), payment.getGatewayOrderId(), gatewayOrderId);
            throw new PaymentConflictException("Gateway order ID does not match payment record");
        }

        // 2. Prevent older events from overwriting newer terminal payment states
        if (payment.getStatus() == PaymentStatus.SUCCESS) {
            log.info("Payment for order {} already in terminal SUCCESS state. Skipping transition.", payment.getOrderNumber());
            return PaymentResponse.fromEntity(payment);
        }

        if (payment.getStatus() == PaymentStatus.REFUND_PENDING || payment.getStatus() == PaymentStatus.REFUNDED) {
            log.info("Payment for order {} is already in refund state {}. Skipping payment transition.",
                    payment.getOrderNumber(), payment.getStatus());
            return PaymentResponse.fromEntity(payment);
        }

        if ((payment.getStatus() == PaymentStatus.DECLINED || payment.getStatus() == PaymentStatus.EXPIRED)
                && (status == PaymentStatus.DECLINED || status == PaymentStatus.EXPIRED)) {
            log.info("Payment for order {} already in terminal failed state {}. Skipping duplicate transition.",
                    payment.getOrderNumber(), payment.getStatus());
            return PaymentResponse.fromEntity(payment);
        }

        if (status == PaymentStatus.SUCCESS) {
            payment.markSuccess(
                    gatewayPaymentId != null ? gatewayPaymentId : payment.getProviderTransactionId(),
                    gatewayPaymentId
            );
        } else if (status == PaymentStatus.DECLINED) {
            payment.markDeclined(failureReason);
        } else if (status == PaymentStatus.EXPIRED) {
            payment.markExpired(failureReason);
        } else {
            payment.markUnknown(failureReason);
        }

        if (gatewayOrderId != null && payment.getGatewayOrderId() == null) {
            payment.setGatewayOrderId(gatewayOrderId);
        }
        if (gatewayPaymentId != null) {
            payment.setGatewayPaymentId(gatewayPaymentId);
        }

        Payment saved = paymentRepository.saveAndFlush(payment);
        log.info("Payment {} transition to {} committed for order {}",
                saved.getPaymentId(), saved.getStatus(), saved.getOrderNumber());

        if (outboxService != null) {
            outboxService.scheduleNotification(
                    saved.getOrderNumber(),
                    saved.getStatus(),
                    saved.getPaymentId(),
                    saved.getGatewayPaymentId(),
                    saved.getFailureReason(),
                    saved.getAmount(),
                    saved.getCurrency()
            );
        }

        return PaymentResponse.fromEntity(saved);
    }

    @Override
    @Transactional
    public void processWebhook(byte[] rawPayload, String signature) {
        log.info("Received Razorpay webhook payload of {} bytes", rawPayload != null ? rawPayload.length : 0);

        if (!paymentProvider.verifyWebhookSignature(rawPayload, signature)) {
            log.warn("Invalid Razorpay webhook signature");
            throw new PaymentAccessDeniedException("Invalid webhook signature from Razorpay");
        }

        try {
            JsonNode root = objectMapper.readTree(rawPayload);
            String event = root.path("event").asText("");
            String eventId = root.path("id").asText("");
            if (eventId.isBlank()) {
                eventId = RazorpaySignatureUtil.calculateHmacSha256(rawPayload, "webhook-fallback");
            }

            PaymentWebhookEvent webhookEvent = null;
            if (webhookEventRepository != null) {
                var existingOpt = webhookEventRepository.findByEventId(eventId);
                if (existingOpt.isPresent()) {
                    PaymentWebhookEvent existing = existingOpt.get();
                    if (PaymentWebhookEvent.STATUS_PROCESSED.equals(existing.getStatus())) {
                        log.info("Webhook event {} already processed. Ignoring duplicate.", eventId);
                        return;
                    }
                    if (PaymentWebhookEvent.STATUS_PROCESSING.equals(existing.getStatus())) {
                        log.info("Webhook event {} is currently being processed. Ignoring concurrent delivery.", eventId);
                        return;
                    }
                    webhookEvent = existing;
                }
            }

            JsonNode paymentEntity = root.path("payload").path("payment").path("entity");
            JsonNode orderEntity = root.path("payload").path("order").path("entity");

            String gatewayPaymentId = paymentEntity.hasNonNull("id") ? paymentEntity.path("id").asText() : null;
            String gatewayOrderId = paymentEntity.hasNonNull("order_id")
                    ? paymentEntity.path("order_id").asText()
                    : (orderEntity.hasNonNull("id") ? orderEntity.path("id").asText() : null);

            String orderNumber = paymentEntity.path("notes").path("orderNumber").asText(
                    orderEntity.path("receipt").asText(null)
            );

            if (webhookEvent == null && webhookEventRepository != null) {
                try {
                    webhookEvent = webhookEventRepository.save(PaymentWebhookEvent.pending(
                            eventId,
                            event,
                            orderNumber,
                            gatewayOrderId,
                            gatewayPaymentId,
                            new String(rawPayload, StandardCharsets.UTF_8),
                            LocalDateTime.now(),
                            null
                    ));
                } catch (org.springframework.dao.DataIntegrityViolationException dive) {
                    log.info("Concurrent webhook delivery for eventId={}. Reloading existing record.", eventId);
                    var existingOpt = webhookEventRepository.findByEventId(eventId);
                    if (existingOpt.isPresent() && PaymentWebhookEvent.STATUS_PROCESSED.equals(existingOpt.get().getStatus())) {
                        log.info("Webhook event {} already processed by concurrent thread.", eventId);
                        return;
                    }
                    webhookEvent = existingOpt.orElse(null);
                }
            }

            // Determine target payment status
            PaymentStatus targetStatus = null;
            String errorReason = null;
            if ("order.paid".equalsIgnoreCase(event) ||
                    "payment.captured".equalsIgnoreCase(event) ||
                    "payment.authorized".equalsIgnoreCase(event)) {
                targetStatus = PaymentStatus.SUCCESS;
            } else if ("payment.failed".equalsIgnoreCase(event)) {
                targetStatus = PaymentStatus.DECLINED;
                errorReason = paymentEntity.path("error_description").asText("Payment failed on gateway");
            }

            if (targetStatus == null) {
                log.info("Received unhandled webhook event: {}. Marking PROCESSED with no payment status change.", event);
                if (webhookEvent != null && webhookEventRepository != null) {
                    webhookEvent.markProcessed();
                    webhookEventRepository.save(webhookEvent);
                }
                return;
            }

            // Look up payment
            Optional<Payment> paymentOpt = Optional.empty();
            if (orderNumber != null && !orderNumber.isBlank()) {
                paymentOpt = paymentRepository.findByOrderNumber(orderNumber);
            }
            if (paymentOpt.isEmpty() && gatewayOrderId != null && !gatewayOrderId.isBlank()) {
                paymentOpt = paymentRepository.findByGatewayOrderId(gatewayOrderId);
            }
            if (paymentOpt.isEmpty() && gatewayPaymentId != null && !gatewayPaymentId.isBlank()) {
                paymentOpt = paymentRepository.findByGatewayPaymentId(gatewayPaymentId);
            }

            if (paymentOpt.isEmpty()) {
                log.warn("Payment record not found for webhook event {} (order={}, gatewayOrder={}). Preserving as PENDING for worker retry.",
                        eventId, orderNumber, gatewayOrderId);
                if (webhookEvent != null && webhookEventRepository != null) {
                    webhookEvent.markPending(LocalDateTime.now().plusSeconds(5), "Payment record not found yet");
                    webhookEventRepository.save(webhookEvent);
                }
                return;
            }

            // Payment found -> apply transition and mark webhook event PROCESSED
            applyPaymentResult(orderNumber, gatewayOrderId, gatewayPaymentId, targetStatus, errorReason);
            if (webhookEvent != null && webhookEventRepository != null) {
                webhookEvent.markProcessed();
                webhookEventRepository.save(webhookEvent);
            }
            log.info("Webhook event {} processed successfully and marked PROCESSED.", eventId);
        } catch (PaymentAccessDeniedException | PaymentConflictException ex) {
            throw ex;
        } catch (Exception e) {
            log.error("Failed to parse and process Razorpay webhook: {}", e.getMessage(), e);
            throw new IllegalStateException("Failed to process Razorpay webhook payload", e);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getPaymentById(String paymentId, Long authenticatedUserId, boolean isAdmin) {
        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found for ID: " + paymentId));

        if (!isAdmin && (authenticatedUserId == null || !authenticatedUserId.equals(payment.getUserId()))) {
            throw new PaymentAccessDeniedException("Authenticated user does not own payment " + paymentId);
        }

        return PaymentResponse.fromEntity(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getPaymentByOrderNumber(String orderNumber, Long authenticatedUserId, boolean isAdmin) {
        Payment payment = paymentRepository.findByOrderNumber(orderNumber)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found for order number: " + orderNumber));

        if (!isAdmin && (authenticatedUserId == null || !authenticatedUserId.equals(payment.getUserId()))) {
            throw new PaymentAccessDeniedException("Authenticated user does not own payment for order " + orderNumber);
        }

        return PaymentResponse.fromEntity(payment);
    }

    @Override
    @Transactional
    public PaymentResponse refundPayment(String paymentId, String idempotencyKey, RefundRequest request) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw new IllegalArgumentException("Idempotency-Key header is required for refunds");
        }
        String normalizedKey = idempotencyKey.trim();

        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found for ID: " + paymentId));

        String beforeStatus = payment.getStatus().name();

        if (payment.getStatus() == PaymentStatus.REFUNDED || payment.getStatus() == PaymentStatus.REFUND_PENDING) {
            if (normalizedKey.equals(payment.getRefundIdempotencyKey())) {
                log.info("Idempotent replay for refund: paymentId={}, status={}, idempotencyKey={}",
                        paymentId, payment.getStatus(), normalizedKey);
                return PaymentResponse.fromEntity(payment);
            }
            String conflictMsg = payment.getStatus() == PaymentStatus.REFUNDED
                    ? "Payment " + paymentId + " has already been refunded"
                    : "Refund already in progress for payment " + paymentId;
            throw new PaymentConflictException(conflictMsg);
        }

        if (payment.getStatus() != PaymentStatus.SUCCESS && payment.getStatus() != PaymentStatus.REFUND_FAILED) {
            throw new PaymentConflictException("Only successful or failed-refund payments can be refunded. Current status: " + payment.getStatus());
        }

        Optional<Payment> existingKeyOwner = paymentRepository.findByRefundIdempotencyKey(normalizedKey);
        if (existingKeyOwner.isPresent() && !existingKeyOwner.get().getPaymentId().equals(paymentId)) {
            throw new PaymentConflictException("Idempotency-Key " + normalizedKey + " is already bound to another payment");
        }

        BigDecimal refundAmount = (request != null && request.amount() != null)
                ? request.amount()
                : payment.getAmount();
        if (refundAmount == null || refundAmount.compareTo(BigDecimal.ZERO) <= 0
                || refundAmount.compareTo(payment.getAmount()) > 0) {
            throw new IllegalArgumentException("Refund amount must be greater than zero and cannot exceed " + payment.getAmount());
        }

        String reason = (request != null && request.reason() != null && !request.reason().isBlank())
                ? request.reason().trim()
                : "Admin initiated refund";

        payment.setRefundIdempotencyKey(normalizedKey);
        payment.markRefundPending();
        payment = paymentRepository.saveAndFlush(payment);

        String targetTxnId = payment.getProviderTransactionId() != null
                ? payment.getProviderTransactionId()
                : (payment.getGatewayPaymentId() != null ? payment.getGatewayPaymentId() : payment.getPaymentId());

        RefundCommand command = new RefundCommand(
                payment.getPaymentId(),
                targetTxnId,
                refundAmount,
                reason
        );

        PaymentProviderResult refundResult;
        try {
            refundResult = paymentProvider.refund(command);
        } catch (Exception ex) {
            log.error("Exception invoking payment provider refund for payment {}: {}", paymentId, ex.getMessage(), ex);
            payment.recordReconciliation();
            Payment pendingSaved = paymentRepository.saveAndFlush(payment);
            recordAuditIfAvailable("PAYMENT_REFUND_PENDING", "PAYMENT", payment.getPaymentId(),
                    beforeStatus, pendingSaved.getStatus().name(), reason);
            return PaymentResponse.fromEntity(pendingSaved);
        }

        if (refundResult != null && (refundResult.status() == PaymentStatus.SUCCESS || refundResult.status() == PaymentStatus.REFUNDED)) {
            payment.markRefunded(refundResult.providerTransactionId());
            Payment updated = paymentRepository.saveAndFlush(payment);
            recordAuditIfAvailable("PAYMENT_REFUNDED", "PAYMENT", payment.getPaymentId(),
                    beforeStatus, updated.getStatus().name(), reason);
            log.info("Payment {} successfully marked as REFUNDED", paymentId);
            return PaymentResponse.fromEntity(updated);
        } else if (refundResult != null && (refundResult.status() == PaymentStatus.DECLINED || refundResult.status() == PaymentStatus.REFUND_FAILED)) {
            payment.markRefundFailed(refundResult.failureReason());
            Payment updated = paymentRepository.saveAndFlush(payment);
            String detailReason = refundResult.failureReason() != null && !refundResult.failureReason().isBlank()
                    ? reason + " (" + refundResult.failureReason() + ")"
                    : reason;
            recordAuditIfAvailable("PAYMENT_REFUND_FAILED", "PAYMENT", payment.getPaymentId(),
                    beforeStatus, updated.getStatus().name(), detailReason);
            log.warn("Payment {} refund marked REFUND_FAILED: {}", paymentId, refundResult.failureReason());
            return PaymentResponse.fromEntity(updated);
        } else {
            payment.recordReconciliation();
            Payment pendingSaved = paymentRepository.saveAndFlush(payment);
            recordAuditIfAvailable("PAYMENT_REFUND_PENDING", "PAYMENT", payment.getPaymentId(),
                    beforeStatus, pendingSaved.getStatus().name(), reason);
            log.warn("Payment {} refund returned ambiguous outcome. Preserving REFUND_PENDING.", paymentId);
            return PaymentResponse.fromEntity(pendingSaved);
        }
    }

    private void recordAuditIfAvailable(
            String actionType,
            String resourceType,
            String resourceId,
            String beforeState,
            String afterState,
            String reason) {
        if (adminAuditLogService != null) {
            adminAuditLogService.record(actionType, resourceType, resourceId, beforeState, afterState, reason);
        }
    }

    @Override
    @Transactional
    public PaymentResponse processInternalRefund(String paymentId, String idempotencyKey, InternalRefundRequest request) {
        log.info("Processing internal refund for paymentId={}, orderNumber={}, idempotencyKey={}",
                paymentId, request.orderNumber(), idempotencyKey);

        Payment payment = paymentRepository.findByPaymentId(paymentId)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found for ID: " + paymentId));

        // 1. Validate order number matches payment
        if (!payment.getOrderNumber().equals(request.orderNumber().trim())) {
            log.warn("Internal refund conflict: payment {} orderNumber is {} but request specified {}",
                    paymentId, payment.getOrderNumber(), request.orderNumber());
            throw new PaymentConflictException("Order number does not match payment record");
        }

        // 2. Validate amount matches original payment
        if (payment.getAmount().compareTo(request.amount()) != 0) {
            log.warn("Internal refund amount mismatch: payment amount is {} but refund requested {}",
                    payment.getAmount(), request.amount());
            throw new PaymentConflictException("Refund amount " + request.amount() + " does not match payment amount " + payment.getAmount());
        }

        // 3. Idempotency checks
        if (idempotencyKey != null && idempotencyKey.equals(payment.getRefundIdempotencyKey())) {
            if (payment.getStatus() == PaymentStatus.REFUNDED) {
                log.info("Idempotent replay: payment {} already REFUNDED with key {}", paymentId, idempotencyKey);
                return PaymentResponse.fromEntity(payment);
            }
            if (payment.getStatus() == PaymentStatus.REFUND_PENDING) {
                log.info("Idempotent replay: payment {} is already in REFUND_PENDING for key {}. Returning existing state without duplicate provider refund.",
                        paymentId, idempotencyKey);
                return PaymentResponse.fromEntity(payment);
            }
        } else if (payment.getStatus() == PaymentStatus.REFUNDED) {
            log.warn("Payment {} already REFUNDED under key {}, new key {}",
                    paymentId, payment.getRefundIdempotencyKey(), idempotencyKey);
            throw new PaymentConflictException("Payment " + paymentId + " has already been refunded");
        }


        if (payment.getStatus() != PaymentStatus.SUCCESS && payment.getStatus() != PaymentStatus.REFUND_PENDING) {
            throw new PaymentConflictException("Only successful or refund-pending payments can be refunded. Current status: " + payment.getStatus());
        }

        // 4. Record refund idempotency key and transition to REFUND_PENDING
        payment.setRefundIdempotencyKey(idempotencyKey);
        if (payment.getStatus() != PaymentStatus.REFUND_PENDING) {
            payment.markRefundPending();
        }
        payment = paymentRepository.saveAndFlush(payment);

        // 5. Invoke downstream payment provider refund
        String targetTxnId = payment.getProviderTransactionId() != null
                ? payment.getProviderTransactionId()
                : (payment.getGatewayPaymentId() != null ? payment.getGatewayPaymentId() : payment.getPaymentId());

        RefundCommand command = new RefundCommand(
                payment.getPaymentId(),
                targetTxnId,
                request.amount(),
                request.reason() != null ? request.reason() : "Internal refund for order " + request.orderNumber()
        );

        PaymentProviderResult refundResult;
        try {
            refundResult = paymentProvider.refund(command);
        } catch (Exception ex) {
            log.error("Exception invoking payment provider refund for payment {}: {}", paymentId, ex.getMessage(), ex);
            // Never mark REFUNDED on timeout or error; preserve REFUND_PENDING
            return PaymentResponse.fromEntity(payment);
        }

        if (refundResult != null && refundResult.status() == PaymentStatus.SUCCESS) {
            payment.markRefunded(refundResult.providerTransactionId());
            Payment saved = paymentRepository.saveAndFlush(payment);
            log.info("Internal refund completed successfully for payment {}, refundTxnId={}",
                    paymentId, refundResult.providerTransactionId());
            return PaymentResponse.fromEntity(saved);
        } else if (refundResult != null && refundResult.status() == PaymentStatus.DECLINED) {
            payment.markRefundFailed(refundResult.failureReason());
            Payment saved = paymentRepository.saveAndFlush(payment);
            log.warn("Internal refund DECLINED for payment {}: {}", paymentId, refundResult.failureReason());
            return PaymentResponse.fromEntity(saved);
        } else {
            // UNKNOWN or ambiguous response -> keep REFUND_PENDING
            log.warn("Internal refund status UNKNOWN for payment {}. Preserving REFUND_PENDING.", paymentId);
            return PaymentResponse.fromEntity(payment);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentResponse> getPendingRefundsForAdmin() {
        return paymentRepository.findByStatusInOrderByCreatedAtDesc(
                List.of(PaymentStatus.REFUND_PENDING, PaymentStatus.REFUND_FAILED)
        ).stream().map(PaymentResponse::fromEntity).toList();
    }
}
