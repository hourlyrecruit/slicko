package com.slicko.payment.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.slicko.common.error.ConflictException;
import com.slicko.common.error.ErrorCode;
import com.slicko.common.error.NotFoundException;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.UpstreamUnavailableException;
import com.slicko.payment.client.OrderPaymentContextClient;
import com.slicko.payment.config.PaymentProperties;
import com.slicko.payment.dto.PaymentRequests;
import com.slicko.payment.dto.PaymentResponses;
import com.slicko.payment.gateway.PaymentGatewayClient;
import com.slicko.payment.gateway.SignatureVerifier;
import java.nio.charset.StandardCharsets;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Service
public class PaymentManagementService {
    private static final Logger log = LoggerFactory.getLogger(PaymentManagementService.class);
    private static final String PAYMENT_SELECT = """
        SELECT id, order_id, customer_auth_user_id, rzp_order_id, rzp_payment_id,
               amount, currency, status, method, captured_at, failed_at, failure_code, failure_reason,
               created_at, expires_at
        FROM payments
        """;
    private static final RowMapper<PaymentRow> PAYMENT_MAPPER = PaymentManagementService::mapPayment;

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final PaymentGatewayClient razorpay;
    private final SignatureVerifier signatures;
    private final OrderPaymentContextClient orderContext;
    private final PaymentProperties properties;
    private final TransactionTemplate transactions;

    public PaymentManagementService(
        JdbcTemplate jdbc,
        ObjectMapper objectMapper,
        PaymentGatewayClient razorpay,
        SignatureVerifier signatures,
        OrderPaymentContextClient orderContext,
        PaymentProperties properties,
        PlatformTransactionManager transactionManager
    ) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.razorpay = razorpay;
        this.signatures = signatures;
        this.orderContext = orderContext;
        this.properties = properties;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public PaymentResponses.Created create(
        PaymentRequests.Create request, UUID authenticatedUser, String idempotencyKey
    ) {
        validateIdempotencyKey(idempotencyKey);
        if (!"INR".equals(request.currency())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Only INR payments are supported");
        }
        if (!request.customerAuthUserId().equals(authenticatedUser)) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "Payment customer does not match the authenticated user");
        }
        PaymentResponses.Created replay = transactions.execute(status -> paymentReplay(request, idempotencyKey));
        if (replay != null) return replay;
        OrderPaymentContextClient.PaymentContext context = orderContext.get(request.orderId());
        if (!context.orderId().equals(request.orderId())
            || !context.customerId().equals(request.customerAuthUserId())) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "Order does not belong to the authenticated user");
        }
        if (context.amountPaise() != request.amountPaise() || !context.currency().equals(request.currency())) {
            throw new SlickoException(ErrorCode.CONFLICT, "Payment amount or currency does not match the order");
        }
        return transactions.execute(status -> createLocked(request, idempotencyKey));
    }

    private PaymentResponses.Created createLocked(PaymentRequests.Create request, String idempotencyKey) {
        acquireLock(request.orderId().toString());
        acquireLock(idempotencyKey);
        String requestHash = hash(object(request));
        List<PaymentRow> prior = jdbc.query(PAYMENT_SELECT + "WHERE idempotency_key = ? FOR UPDATE",
            PAYMENT_MAPPER, idempotencyKey);
        if (!prior.isEmpty()) {
            PaymentRow row = prior.getFirst();
            String savedHash = jdbc.queryForObject("SELECT request_hash FROM payments WHERE id = ?",
                String.class, row.id());
            if (savedHash != null && !savedHash.trim().equals(requestHash)) {
                throw new ConflictException("Idempotency key was already used with a different request");
            }
            return created(row);
        }
        List<PaymentRow> active = jdbc.query(PAYMENT_SELECT
                + "WHERE order_id = ? AND status IN ('CREATED','AUTHORIZED','CAPTURED') FOR UPDATE",
            PAYMENT_MAPPER, request.orderId());
        if (!active.isEmpty()) {
            throw new ConflictException("Order already has an active payment");
        }
        int attempt = jdbc.queryForObject(
            "SELECT COALESCE(MAX(attempt_no), 0) + 1 FROM payments WHERE order_id = ?",
            Integer.class, request.orderId());
        if (attempt > 3) throw new ConflictException("Payment attempt limit reached");

        Instant expires = Instant.now().plusSeconds(15 * 60);
        JsonNode gatewayOrder = razorpay.createOrder(
            request.amountPaise(), request.currency(), request.orderId().toString(), idempotencyKey, expires);
        String gatewayOrderId = gatewayOrder.path("id").asText("");
        if (!gatewayOrderId.matches("^order_[A-Za-z0-9]+$")
            || gatewayOrder.path("amount").asLong(-1) != request.amountPaise()
            || !gatewayOrder.path("currency").asText("").equals(request.currency())) {
            throw new UpstreamUnavailableException("Payment gateway returned an invalid order");
        }
        UUID paymentId = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO payments
              (id, order_id, customer_auth_user_id, attempt_no, rzp_order_id, amount, currency,
               status, idempotency_key, request_hash, expires_at, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?, 'CREATED', ?, ?, ?, now(), now())
            """, paymentId, request.orderId(), request.customerAuthUserId(), attempt, gatewayOrderId,
            request.amountPaise(), request.currency(), idempotencyKey, requestHash, Timestamp.from(expires));
        transaction(paymentId, "CREATE", "SUCCESS",
            object(Map.of("orderId", request.orderId(), "amountPaise", request.amountPaise())),
            object(Map.of("gatewayOrderId", gatewayOrderId, "status", "created")));
        event(request.orderId(), "PAYMENT_INITIATED", Map.of(
            "paymentId", paymentId, "orderId", request.orderId(), "amountPaise", request.amountPaise(),
            "gatewayOrderId", gatewayOrderId, "expiresAt", expires));
        return new PaymentResponses.Created(paymentId, request.orderId(), "RAZORPAY", gatewayOrderId,
            request.amountPaise(), request.currency(), "CREATED", keyId(), expires);
    }

    public PaymentResponses.Status get(UUID paymentId, UUID authenticatedUser) {
        PaymentRow row = paymentById(paymentId);
        if (!row.customerId().equals(authenticatedUser)) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "Payment does not belong to the authenticated user");
        }
        return status(row);
    }

    public PaymentResponses.Status getInternal(UUID paymentId) {
        return status(paymentById(paymentId));
    }

    public PaymentResponses.Status getByOrder(UUID orderId) {
        List<PaymentRow> rows = jdbc.query(PAYMENT_SELECT + "WHERE order_id = ? ORDER BY attempt_no DESC LIMIT 1",
            PAYMENT_MAPPER, orderId);
        if (rows.isEmpty()) throw new NotFoundException("Payment not found for order");
        return status(rows.getFirst());
    }

    public PaymentResponses.Page<PaymentResponses.Status> adminPayments(
        String filterStatus, UUID orderId, String gatewayPaymentId, int page, int size
    ) {
        validatePage(page, size);
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        java.util.ArrayList<Object> args = new java.util.ArrayList<>();
        if (filterStatus != null && !filterStatus.isBlank()) {
            requireOneOf(filterStatus, "CREATED", "AUTHORIZED", "CAPTURED", "FAILED", "EXPIRED");
            where.append(" AND status = ?");
            args.add(filterStatus);
        }
        if (orderId != null) {
            where.append(" AND order_id = ?");
            args.add(orderId);
        }
        if (gatewayPaymentId != null && !gatewayPaymentId.isBlank()) {
            where.append(" AND rzp_payment_id = ?");
            args.add(gatewayPaymentId);
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM payments" + where, Long.class, args.toArray());
        args.add(size);
        args.add(page * size);
        List<PaymentRow> rows = jdbc.query(PAYMENT_SELECT + where
            + " ORDER BY created_at DESC LIMIT ? OFFSET ?", PAYMENT_MAPPER, args.toArray());
        return new PaymentResponses.Page<>(rows.stream().map(this::status).toList(), page, size,
            total == null ? 0 : total);
    }

    public PaymentResponses.Page<PaymentResponses.Refund> adminRefunds(
        String filterStatus, UUID orderId, int page, int size
    ) {
        validatePage(page, size);
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        java.util.ArrayList<Object> args = new java.util.ArrayList<>();
        if (filterStatus != null && !filterStatus.isBlank()) {
            requireOneOf(filterStatus, "INITIATED", "PROCESSED", "FAILED");
            where.append(" AND status = ?");
            args.add(filterStatus);
        }
        if (orderId != null) {
            where.append(" AND order_id = ?");
            args.add(orderId);
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM refunds" + where, Long.class, args.toArray());
        args.add(size);
        args.add(page * size);
        List<RefundRow> rows = jdbc.query("""
            SELECT id, payment_id, amount, status, rzp_refund_id, order_id, seller_order_id, processed_at
            FROM refunds
            """ + where + " ORDER BY created_at DESC LIMIT ? OFFSET ?", PaymentManagementService::mapRefund,
            args.toArray());
        return new PaymentResponses.Page<>(rows.stream().map(this::refundResponse).toList(), page, size,
            total == null ? 0 : total);
    }

    public PaymentResponses.Verified verify(
        UUID paymentId, UUID authenticatedUser, PaymentRequests.Verify request
    ) {
        PaymentRow row = paymentById(paymentId);
        if (!row.customerId().equals(authenticatedUser)) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "Payment does not belong to the authenticated user");
        }
        if (!row.gatewayOrderId().equals(request.razorpayOrderId())
            || !signatures.verifyCheckout(request.razorpayOrderId(), request.razorpayPaymentId(),
                request.razorpaySignature())) {
            throw new SlickoException(ErrorCode.PAYMENT_SIGNATURE_INVALID, "Payment signature is invalid");
        }
        JsonNode payment = razorpay.getPayment(request.razorpayPaymentId());
        if (!row.gatewayOrderId().equals(payment.path("order_id").asText())
            || payment.path("amount").asLong(-1) != row.amount()
            || !row.currency().equals(payment.path("currency").asText())) {
            throw new SlickoException(ErrorCode.PAYMENT_SIGNATURE_INVALID,
                "Gateway payment does not match the local payment");
        }
        String providerStatus = payment.path("status").asText("");
        transactions.executeWithoutResult(status -> {
            PaymentRow current = paymentByIdForUpdate(paymentId);
            if ("CAPTURED".equals(current.status()) && current.gatewayPaymentId() != null
                && !current.gatewayPaymentId().equals(request.razorpayPaymentId())) {
                if ("captured".equalsIgnoreCase(providerStatus)) {
                    recordReconciliationCase(paymentId, "DUPLICATE_CAPTURE");
                    log.error("A second Razorpay payment was captured for the same payment order; paymentId={}",
                        paymentId);
                }
                transaction(paymentId, "VERIFY", "SUCCESS",
                    object(Map.of("gatewayPaymentId", request.razorpayPaymentId())),
                    object(Map.of("status", providerStatus, "result", "already-captured")));
                return;
            }
            jdbc.update("""
                UPDATE payments SET rzp_payment_id = ?, method = ?, updated_at = now()
                WHERE id = ?
                """, request.razorpayPaymentId(), safeMethod(payment.path("method").asText(null)), paymentId);
            transaction(paymentId, "VERIFY", "SUCCESS", object(Map.of("gatewayPaymentId", request.razorpayPaymentId())),
                object(Map.of("status", providerStatus)));
            updatePaymentState(current, providerStatus, request.razorpayPaymentId(),
                safeMethod(payment.path("method").asText(null)));
        });
        PaymentRow refreshed = paymentById(paymentId);
        return new PaymentResponses.Verified(paymentId, refreshed.status(),
            refreshed.capturedAt());
    }

    public PaymentResponses.Refund refund(
        UUID paymentId, PaymentRequests.Refund request, String idempotencyKey, UUID initiatedBy
    ) {
        validateIdempotencyKey(idempotencyKey);
        String requestHash = hash(object(new RefundRequestHash(
            paymentId, request.orderId(), request.sellerOrderId(), request.amountPaise(),
            request.reasonCode(), request.reason())));
        UUID refundId = transactions.execute(status -> reserveRefund(
            paymentId, request, idempotencyKey, requestHash, initiatedBy));
        List<RefundRow> existing = refundById(refundId);
        RefundRow existingRefund = existing.getFirst();
        if (existingRefund.status().equals("PROCESSED") || existingRefund.status().equals("FAILED")
            || existingRefund.gatewayRefundId() != null) {
            if (existingRefund.status().equals("FAILED")) {
                throw new UpstreamUnavailableException("Refund gateway request failed; use a new idempotency key to retry");
            }
            return refundResponse(existingRefund);
        }
        PaymentRow payment = paymentById(paymentId);
        if (payment.gatewayPaymentId() == null) {
            throw new ConflictException("Captured payment has no gateway payment identifier");
        }
        JsonNode gatewayRefund;
        try {
            gatewayRefund = razorpay.refund(payment.gatewayPaymentId(), request.amountPaise(),
                idempotencyKey, request.reason() == null ? request.reasonCode() : request.reason());
        } catch (UpstreamUnavailableException exception) {
            markRefundFailed(refundId, paymentId, request, "Gateway refund request failed");
            throw exception;
        }
        String gatewayRefundId = gatewayRefund.path("id").asText("");
        if (!gatewayRefundId.matches("^rfnd_[A-Za-z0-9]+$")) {
            markRefundFailed(refundId, paymentId, request, "Gateway returned an invalid refund");
            throw new UpstreamUnavailableException("Payment gateway returned an invalid refund");
        }
        String gatewayStatus = gatewayRefund.path("status").asText("pending");
        transactions.executeWithoutResult(status -> {
            jdbc.update("UPDATE refunds SET rzp_refund_id = ?, updated_at = now() WHERE id = ?",
                gatewayRefundId, refundId);
            transaction(paymentId, "REFUND", "SUCCESS",
                object(Map.of("amountPaise", request.amountPaise())), object(Map.of("gatewayRefundId", gatewayRefundId)));
            if ("processed".equalsIgnoreCase(gatewayStatus)) {
                completeRefund(refundId, paymentId, request, gatewayRefundId);
            }
        });
        return refundResponse(refundById(refundId).getFirst());
    }

    private UUID reserveRefund(
        UUID paymentId, PaymentRequests.Refund request, String key, String requestHash, UUID initiatedBy
    ) {
        acquireLock(key);
        List<RefundRow> prior = refundByKeyForUpdate(key);
        if (!prior.isEmpty()) {
            RefundRow refund = prior.getFirst();
            String savedHash = jdbc.queryForObject("SELECT request_hash FROM refunds WHERE id = ?",
                String.class, refund.id());
            if (savedHash != null && !savedHash.trim().equals(requestHash)) {
                throw new ConflictException("Idempotency key was already used with a different refund");
            }
            return refund.id();
        }
        PaymentRow payment = paymentByIdForUpdate(paymentId);
        if (!"CAPTURED".equals(payment.status())) {
            throw new ConflictException("Payment is not captured");
        }
        if (!payment.orderId().equals(request.orderId())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Refund order does not match payment order");
        }
        Long reserved = jdbc.queryForObject("""
            SELECT COALESCE(SUM(amount), 0) FROM refunds
            WHERE payment_id = ? AND status IN ('INITIATED','PROCESSED')
            """, Long.class, paymentId);
        if (request.amountPaise() <= 0 || reserved > payment.amount()
            || request.amountPaise() > payment.amount() - reserved) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Refund exceeds the remaining captured balance");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
            INSERT INTO refunds
              (id, payment_id, order_id, seller_order_id, amount, status, reason, reason_code,
               idempotency_key, request_hash, initiated_by, attempt_count, created_at, updated_at)
            VALUES (?, ?, ?, ?, ?, 'INITIATED', ?, ?, ?, ?, ?, 1, now(), now())
            """, id, paymentId, request.orderId(), request.sellerOrderId(), request.amountPaise(),
            request.reason(), request.reasonCode(), key, requestHash, initiatedBy);
        transaction(paymentId, "REFUND", "PENDING",
            object(Map.of("refundId", id, "amountPaise", request.amountPaise())),
            object(Map.of("status", "INITIATED")));
        event(request.orderId(), "REFUND_INITIATED", refundPayload(
            id, paymentId, request, Map.of()));
        return id;
    }

    private void markRefundFailed(UUID refundId, UUID paymentId, PaymentRequests.Refund request, String reason) {
        transactions.executeWithoutResult(status -> {
            Integer attempts = jdbc.queryForObject("SELECT attempt_count FROM refunds WHERE id = ?",
                Integer.class, refundId);
            int attemptCount = attempts == null ? 1 : attempts;
            Instant retryAt = attemptCount < 5
                ? Instant.now().plusSeconds(Math.min(300, 1L << Math.min(attemptCount, 8)))
                : null;
            int updated = jdbc.update("""
                UPDATE refunds SET status = 'FAILED', failed_at = now(), failure_reason = ?,
                    retry_after = ?, updated_at = now() WHERE id = ? AND status = 'INITIATED'
                """, truncate(reason), retryAt == null ? null : Timestamp.from(retryAt), refundId);
            if (updated == 0) return;
            transaction(paymentId, "REFUND", "FAILURE", object(Map.of("amountPaise", request.amountPaise())),
                object(Map.of("result", "failure")));
            event(request.orderId(), "REFUND_FAILED", Map.of(
                "refundId", refundId, "paymentId", paymentId, "orderId", request.orderId(),
                "amountPaise", request.amountPaise(), "failureReason", "Gateway refund request failed",
                "attempts", attemptCount));
        });
    }

    private void recordReconciliationCase(UUID paymentId, String reason) {
        jdbc.update("""
            INSERT INTO payment_reconciliation_cases (payment_id, reason, status)
            VALUES (?, ?, 'OPEN')
            ON CONFLICT (payment_id, reason) DO UPDATE SET last_detected_at = now()
            WHERE payment_reconciliation_cases.status = 'OPEN'
            """, paymentId, reason);
    }

    public void retryFailedRefunds() {
        List<RetryRefund> candidates = transactions.execute(status -> {
            List<RetryRefund> selected = jdbc.query("""
                SELECT r.id, r.payment_id, r.order_id, r.seller_order_id, r.amount, r.reason_code, r.reason,
                       r.idempotency_key, r.attempt_count, p.rzp_payment_id
                FROM refunds r JOIN payments p ON p.id = r.payment_id
                WHERE r.status = 'FAILED' AND r.attempt_count < 5 AND r.retry_after <= now()
                ORDER BY r.retry_after LIMIT 25 FOR UPDATE OF r SKIP LOCKED
                """, (rs, row) -> new RetryRefund(
                    rs.getObject("id", UUID.class), rs.getObject("payment_id", UUID.class),
                    rs.getObject("order_id", UUID.class), rs.getObject("seller_order_id", UUID.class),
                    rs.getLong("amount"), rs.getString("reason_code"), rs.getString("reason"),
                    rs.getString("idempotency_key"), rs.getInt("attempt_count") + 1,
                    rs.getString("rzp_payment_id")));
            for (RetryRefund candidate : selected) {
                jdbc.update("""
                    UPDATE refunds SET status = 'INITIATED', attempt_count = ?, failed_at = NULL,
                        retry_after = NULL, updated_at = now() WHERE id = ?
                    """, candidate.attemptCount(), candidate.refundId());
            }
            return selected;
        });
        if (candidates == null) return;
        for (RetryRefund candidate : candidates) {
            PaymentRequests.Refund request = candidate.request();
            try {
                JsonNode gatewayRefund = razorpay.refund(candidate.gatewayPaymentId(), candidate.amount(),
                    candidate.idempotencyKey(), request.reason() == null
                        ? request.reasonCode() : request.reason());
                String gatewayRefundId = gatewayRefund.path("id").asText("");
                if (!gatewayRefundId.matches("^rfnd_[A-Za-z0-9]+$")) {
                    throw new UpstreamUnavailableException("Payment gateway returned an invalid refund");
                }
                transactions.executeWithoutResult(status -> {
                    jdbc.update("UPDATE refunds SET rzp_refund_id = ?, updated_at = now() WHERE id = ?",
                        gatewayRefundId, candidate.refundId());
                    transaction(candidate.paymentId(), "REFUND", "SUCCESS",
                        object(Map.of("amountPaise", candidate.amount())),
                        object(Map.of("gatewayRefundId", gatewayRefundId)));
                    if ("processed".equalsIgnoreCase(gatewayRefund.path("status").asText(""))) {
                        completeRefund(candidate.refundId(), candidate.paymentId(), request, gatewayRefundId);
                    }
                });
            } catch (UpstreamUnavailableException exception) {
                log.error("Refund retry failed; refundId={} attempt={}",
                    candidate.refundId(), candidate.attemptCount(), exception);
                markRefundFailed(candidate.refundId(), candidate.paymentId(), request,
                    "Gateway refund request failed");
            }
        }
    }

    private void completeRefund(
        UUID refundId, UUID paymentId, PaymentRequests.Refund request, String gatewayRefundId
    ) {
        int updated = jdbc.update("""
            UPDATE refunds SET status = 'PROCESSED', processed_at = now(), updated_at = now()
            WHERE id = ? AND status <> 'PROCESSED'
            """, refundId);
        if (updated == 0) return;
        event(request.orderId(), "REFUND_COMPLETED", refundPayload(refundId, paymentId, request,
            Map.of("gatewayRefundId", gatewayRefundId, "processedAt", Instant.now())));
    }

    public void ingestWebhook(String eventId, String signature, byte[] rawBody) {
        if (eventId == null || eventId.isBlank() || eventId.length() > 64) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "X-Razorpay-Event-Id is required");
        }
        boolean valid = signatures.verifyWebhook(rawBody, signature);
        JsonNode body = null;
        String eventType = "unverified";
        String stored = "{}";
        if (valid) {
            try {
                body = objectMapper.readTree(rawBody);
                if (body == null || !body.isObject()) throw new JsonProcessingException("Expected a JSON object") {};
                eventType = body.path("event").asText("unknown");
                if (eventType.length() > 60) eventType = "unknown";
                stored = redact(body).toString();
            } catch (IOException exception) {
                throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Webhook payload is invalid JSON");
            }
        }
        String finalType = eventType;
        String finalStored = stored;
        transactions.executeWithoutResult(status -> {
            jdbc.update("""
                INSERT INTO payment_webhook_events
                  (event_id, event_type, payload, signature_valid, status, received_at)
                VALUES (?, ?, ?::jsonb, ?, ?, now())
                ON CONFLICT (event_id) DO UPDATE SET
                  event_type = EXCLUDED.event_type, payload = EXCLUDED.payload,
                  signature_valid = true, status = 'RECEIVED', received_at = now()
                WHERE payment_webhook_events.signature_valid = false
                  AND EXCLUDED.signature_valid = true
                """, eventId, finalType, finalStored, valid, valid ? "RECEIVED" : "IGNORED");
        });
        if (!valid) throw new SlickoException(ErrorCode.PAYMENT_SIGNATURE_INVALID, "Webhook signature is invalid");
    }

    public void processPendingWebhookEvents() {
        int abandoned = jdbc.update("""
            UPDATE payment_webhook_events SET status = 'FAILED', processed_at = now()
            WHERE status = 'RECEIVED' AND received_at < now() - interval '1 day'
            """);
        if (abandoned > 0) {
            log.error("Webhook events exceeded the one-day processing window; count={}", abandoned);
        }
        List<String> eventIds = jdbc.query("""
            SELECT event_id FROM payment_webhook_events
            WHERE status = 'RECEIVED' ORDER BY received_at LIMIT 50
            """, (rs, row) -> rs.getString(1));
        for (String eventId : eventIds) {
            try {
                transactions.execute(status -> processWebhook(eventId));
            } catch (RuntimeException exception) {
                log.error("Webhook event processing failed; eventId={}", eventId, exception);
                jdbc.update("""
                    UPDATE payment_webhook_events SET status = 'FAILED', processed_at = now()
                    WHERE event_id = ? AND status = 'RECEIVED'
                    """, eventId);
            }
        }
    }

    public void consumeOrderEvent(JsonNode envelope) {
        UUID eventId;
        try {
            eventId = UUID.fromString(envelope.path("eventId").asText(""));
        } catch (IllegalArgumentException exception) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Order event has an invalid eventId");
        }
        String type = envelope.path("eventType").asText("");
        JsonNode payload = envelope.path("payload");
        if (type.isBlank() || !payload.isObject()) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Order event is missing its type or payload");
        }
        transactions.executeWithoutResult(status -> {
            int inserted = jdbc.update("""
                INSERT INTO processed_events (event_id, consumer, processed_at)
                VALUES (?, 'payment-service', now()) ON CONFLICT (event_id) DO NOTHING
                """, eventId);
            if (inserted == 0) return;
            UUID orderId;
            try {
                orderId = UUID.fromString(payload.path("orderId").asText(
                    envelope.path("aggregateId").asText("")));
            } catch (IllegalArgumentException exception) {
                throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Order event has an invalid orderId");
            }
            if ("ORDER_CANCELLED".equals(type)) {
                List<PaymentRow> payments = jdbc.query(PAYMENT_SELECT
                    + "WHERE order_id = ? AND status = 'CREATED' FOR UPDATE", PAYMENT_MAPPER, orderId);
                for (PaymentRow payment : payments) {
                    jdbc.update("""
                        UPDATE payments SET status = 'EXPIRED', updated_at = now()
                        WHERE id = ? AND status = 'CREATED'
                        """, payment.id());
                    transaction(payment.id(), "WEBHOOK", "SUCCESS",
                        object(Map.of("orderEvent", "ORDER_CANCELLED")),
                        object(Map.of("status", "EXPIRED")));
                    event(orderId, "PAYMENT_EXPIRED", Map.of(
                        "paymentId", payment.id(), "orderId", orderId, "expiredAt", Instant.now()));
                }
            } else if ("ORDER_REFUND_PENDING".equals(type)) {
                Integer count = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM refunds WHERE order_id = ?
                    """, Integer.class, orderId);
                if (count == null || count == 0) {
                    log.error("Order is marked refund-pending without a payment refund record; orderId={}", orderId);
                }
            } else if ("ORDER_CONFIRMED".equals(type)) {
                jdbc.update("""
                    UPDATE payments SET order_confirmed_at = COALESCE(order_confirmed_at, now())
                    WHERE order_id = ?
                    """, orderId);
                jdbc.update("""
                    UPDATE payment_reconciliation_cases SET status = 'RESOLVED', resolved_at = now()
                    WHERE status = 'OPEN' AND payment_id IN
                      (SELECT id FROM payments WHERE order_id = ?)
                    """, orderId);
            }
        });
    }

    public void expireStalePayments() {
        transactions.executeWithoutResult(status -> {
            List<PaymentRow> payments = jdbc.query(PAYMENT_SELECT + """
                WHERE status = 'CREATED' AND expires_at <= now()
                ORDER BY expires_at LIMIT 100 FOR UPDATE SKIP LOCKED
                """, PAYMENT_MAPPER);
            for (PaymentRow payment : payments) {
                jdbc.update("""
                    UPDATE payments SET status = 'EXPIRED', updated_at = now()
                    WHERE id = ? AND status = 'CREATED'
                    """, payment.id());
                transaction(payment.id(), "WEBHOOK", "SUCCESS",
                    object(Map.of("reason", "PAYMENT_ORDER_EXPIRED")),
                    object(Map.of("status", "EXPIRED")));
                event(payment.orderId(), "PAYMENT_EXPIRED", Map.of(
                    "paymentId", payment.id(), "orderId", payment.orderId(), "expiredAt", Instant.now()));
            }
        });
    }

    public void reconcileUnconfirmedCaptures() {
        transactions.executeWithoutResult(status -> {
            List<PaymentRow> payments = jdbc.query(PAYMENT_SELECT + """
                WHERE status = 'CAPTURED' AND order_confirmed_at IS NULL
                  AND captured_at < now() - interval '5 minutes'
                ORDER BY captured_at LIMIT 100 FOR UPDATE SKIP LOCKED
                """, PAYMENT_MAPPER);
            for (PaymentRow payment : payments) {
                jdbc.update("""
                    INSERT INTO payment_reconciliation_cases (payment_id, reason, status)
                    VALUES (?, 'CAPTURE_NOT_CONFIRMED', 'OPEN')
                    ON CONFLICT (payment_id, reason) DO UPDATE
                    SET last_detected_at = now()
                    WHERE payment_reconciliation_cases.status = 'OPEN'
                    """, payment.id());
                log.error("Captured payment has no order confirmation; paymentId={} orderId={}",
                    payment.id(), payment.orderId());
            }
        });
    }

    private boolean processWebhook(String eventId) {
        List<JsonNode> rows = jdbc.query("""
            SELECT payload FROM payment_webhook_events
            WHERE event_id = ? AND status = 'RECEIVED' FOR UPDATE
            """, (rs, row) -> {
                try {
                    return objectMapper.readTree(rs.getString(1));
                } catch (JsonProcessingException exception) {
                    throw new SQLException("Stored webhook payload is invalid JSON", exception);
                }
            }, eventId);
        if (rows.isEmpty()) return true;
        JsonNode body = rows.getFirst();
        String type = body.path("event").asText("");
        JsonNode entity = body.path("payload").path("payment").path("entity");
        if (type.startsWith("refund.")) {
            if (!processRefundWebhook(type, body.path("payload").path("refund").path("entity"))) return false;
        } else if (type.startsWith("payment.")) {
            String gatewayPaymentId = entity.path("id").asText("");
            String gatewayOrderId = entity.path("order_id").asText("");
            List<PaymentRow> matches = jdbc.query(PAYMENT_SELECT
                + "WHERE rzp_order_id = ? OR rzp_payment_id = ? FOR UPDATE",
                PAYMENT_MAPPER, gatewayOrderId, gatewayPaymentId);
            if (matches.isEmpty()) return false;
            PaymentRow payment = matches.getFirst();
            if (entity.path("amount").asLong(-1) != payment.amount()
                || !payment.currency().equals(entity.path("currency").asText())) {
                log.error("Razorpay payment webhook amount or currency mismatch; paymentId={}", payment.id());
                throw new SlickoException(ErrorCode.VALIDATION_FAILED,
                    "Webhook payment amount or currency does not match");
            }
            transaction(payment.id(), "WEBHOOK", "SUCCESS",
                object(Map.of("eventType", type)),
                object(Map.of("gatewayPaymentId", gatewayPaymentId, "status", entity.path("status").asText())));
            if ("CAPTURED".equals(payment.status()) && payment.gatewayPaymentId() != null
                && !payment.gatewayPaymentId().equals(gatewayPaymentId)) {
                if ("captured".equalsIgnoreCase(entity.path("status").asText())) {
                    recordReconciliationCase(payment.id(), "DUPLICATE_CAPTURE");
                    log.error("A second Razorpay payment was captured for the same payment order; paymentId={}",
                        payment.id());
                }
                jdbc.update("""
                    UPDATE payment_webhook_events SET status = 'PROCESSED', processed_at = now()
                    WHERE event_id = ?
                    """, eventId);
                return true;
            }
            jdbc.update("UPDATE payments SET rzp_payment_id = ?, method = ? WHERE id = ?",
                gatewayPaymentId, safeMethod(entity.path("method").asText(null)), payment.id());
            updatePaymentState(payment, entity.path("status").asText(type.substring("payment.".length())),
                gatewayPaymentId, safeMethod(entity.path("method").asText(null)));
        } else {
            jdbc.update("""
                UPDATE payment_webhook_events SET status = 'IGNORED', processed_at = now()
                WHERE event_id = ?
                """, eventId);
            return true;
        }
        jdbc.update("""
            UPDATE payment_webhook_events SET status = 'PROCESSED', processed_at = now()
            WHERE event_id = ?
            """, eventId);
        return true;
    }

    private boolean processRefundWebhook(String type, JsonNode entity) {
        String gatewayRefundId = entity.path("id").asText("");
        List<RefundRow> refunds = jdbc.query("""
            SELECT id, payment_id, amount, status, rzp_refund_id, order_id, seller_order_id
            FROM refunds WHERE rzp_refund_id = ? FOR UPDATE
            """, PaymentManagementService::mapRefund, gatewayRefundId);
        if (refunds.isEmpty()) return false;
        RefundRow refund = refunds.getFirst();
        if ("refund.processed".equals(type) && !"PROCESSED".equals(refund.status())) {
            PaymentRequests.Refund request = new PaymentRequests.Refund(
                refund.orderId(), refund.sellerOrderId(), refund.amount(), "REFUND", null);
            transaction(refund.paymentId(), "REFUND", "SUCCESS",
                object(Map.of("gatewayRefundId", gatewayRefundId)),
                object(Map.of("status", "processed")));
            completeRefund(refund.id(), refund.paymentId(), request, gatewayRefundId);
        } else if ("refund.failed".equals(type)) {
            int updated = jdbc.update("""
                UPDATE refunds SET status = 'FAILED', failed_at = now(),
                    retry_after = CASE WHEN attempt_count < 5
                        THEN now() + (LEAST(300, power(2, attempt_count)::int) * interval '1 second')
                        ELSE NULL END,
                    updated_at = now() WHERE id = ? AND status <> 'PROCESSED'
                """, refund.id());
            if (updated > 0) {
                transaction(refund.paymentId(), "REFUND", "FAILURE",
                    object(Map.of("gatewayRefundId", gatewayRefundId)),
                    object(Map.of("status", "failed")));
                event(refund.orderId(), "REFUND_FAILED", Map.of(
                    "refundId", refund.id(), "paymentId", refund.paymentId(), "orderId", refund.orderId(),
                    "amountPaise", refund.amount(), "failureReason", "Gateway marked refund failed",
                    "attempts", 1));
            }
        }
        return true;
    }

    private void updatePaymentState(
        PaymentRow payment, String providerStatus, String gatewayPaymentId, String method
    ) {
        String next = switch (providerStatus.toLowerCase()) {
            case "captured" -> "CAPTURED";
            case "authorized" -> "AUTHORIZED";
            case "failed" -> "FAILED";
            case "created", "pending" -> "CREATED";
            default -> payment.status();
        };
        if (payment.status().equals("CAPTURED")) return;
        if ((payment.status().equals("FAILED") || payment.status().equals("EXPIRED"))
            && !"CAPTURED".equals(next)) return;
        if ("CAPTURED".equals(next)) {
            jdbc.update("""
                UPDATE payments SET status = 'CAPTURED', rzp_payment_id = ?, method = ?,
                    captured_at = COALESCE(captured_at, now()), updated_at = now() WHERE id = ?
                """, gatewayPaymentId, method, payment.id());
            event(payment.orderId(), "PAYMENT_SUCCESSFUL", Map.of(
                "paymentId", payment.id(), "orderId", payment.orderId(), "amountPaise", payment.amount(),
                "currency", payment.currency(), "gatewayPaymentId", gatewayPaymentId,
                "capturedAt", Instant.now(), "method", method == null ? "" : method));
        } else if ("FAILED".equals(next)) {
            jdbc.update("""
                UPDATE payments SET status = 'FAILED', failed_at = COALESCE(failed_at, now()),
                    updated_at = now() WHERE id = ?
                """, payment.id());
            event(payment.orderId(), "PAYMENT_FAILED", Map.of(
                "paymentId", payment.id(), "orderId", payment.orderId(),
                "failureCode", "GATEWAY_PAYMENT_FAILED", "failureReason", "Gateway reported payment failure",
                "failedAt", Instant.now()));
        } else if ("AUTHORIZED".equals(next)) {
            jdbc.update("""
                UPDATE payments SET status = 'AUTHORIZED', rzp_payment_id = ?, method = ?, updated_at = now()
                WHERE id = ?
                """, gatewayPaymentId, method, payment.id());
        }
    }

    private PaymentRow paymentById(UUID paymentId) {
        List<PaymentRow> rows = jdbc.query(PAYMENT_SELECT + "WHERE id = ?", PAYMENT_MAPPER, paymentId);
        if (rows.isEmpty()) throw new NotFoundException("Payment not found");
        return rows.getFirst();
    }

    private PaymentResponses.Created paymentReplay(PaymentRequests.Create request, String idempotencyKey) {
        acquireLock(idempotencyKey);
        List<PaymentRow> prior = jdbc.query(PAYMENT_SELECT + "WHERE idempotency_key = ? FOR UPDATE",
            PAYMENT_MAPPER, idempotencyKey);
        if (prior.isEmpty()) return null;
        PaymentRow row = prior.getFirst();
        String requestHash = hash(object(request));
        String savedHash = jdbc.queryForObject("SELECT request_hash FROM payments WHERE id = ?",
            String.class, row.id());
        if (savedHash != null && !savedHash.trim().equals(requestHash)) {
            throw new ConflictException("Idempotency key was already used with a different request");
        }
        return created(row);
    }

    private PaymentRow paymentByIdForUpdate(UUID paymentId) {
        List<PaymentRow> rows = jdbc.query(PAYMENT_SELECT + "WHERE id = ? FOR UPDATE", PAYMENT_MAPPER, paymentId);
        if (rows.isEmpty()) throw new NotFoundException("Payment not found");
        return rows.getFirst();
    }

    private PaymentResponses.Status status(PaymentRow row) {
        Long refunded = jdbc.queryForObject("""
            SELECT COALESCE(SUM(amount), 0) FROM refunds WHERE payment_id = ? AND status = 'PROCESSED'
            """, Long.class, row.id());
        return new PaymentResponses.Status(row.id(), row.orderId(), "RAZORPAY", row.gatewayOrderId(),
            row.gatewayPaymentId(), row.amount(), row.currency(), row.status(), row.method(), row.capturedAt(), refunded);
    }

    private PaymentResponses.Created created(PaymentRow row) {
        return new PaymentResponses.Created(row.id(), row.orderId(), "RAZORPAY", row.gatewayOrderId(),
            row.amount(), row.currency(), row.status(), keyId(), row.expiresAt());
    }

    private List<RefundRow> refundById(UUID id) {
        return jdbc.query("""
            SELECT id, payment_id, amount, status, rzp_refund_id, order_id, seller_order_id, processed_at
            FROM refunds WHERE id = ?
            """, PaymentManagementService::mapRefund, id);
    }

    private List<RefundRow> refundByKeyForUpdate(String key) {
        return jdbc.query("""
            SELECT id, payment_id, amount, status, rzp_refund_id, order_id, seller_order_id, processed_at
            FROM refunds WHERE idempotency_key = ? FOR UPDATE
            """, PaymentManagementService::mapRefund, key);
    }

    private PaymentResponses.Refund refundResponse(RefundRow row) {
        return new PaymentResponses.Refund(row.id(), row.paymentId(), row.amount(), row.status(),
            row.gatewayRefundId(), row.processedAt());
    }

    private void transaction(UUID paymentId, String type, String status, String request, String response) {
        jdbc.update("""
            INSERT INTO payment_transactions (payment_id, type, status, raw_response, created_at)
            VALUES (?, ?, ?, ?::jsonb, now())
            """, paymentId, type, status, object(Map.of("request", request, "response", response)));
    }

    private void event(UUID orderId, String type, Map<String, ?> payload) {
        String eventPayload = object(payload);
        jdbc.update("""
            INSERT INTO outbox_events (aggregate_id, topic, event_key, event_type, payload, headers, created_at)
            VALUES (?, ?, ?, ?, ?::jsonb, '{}'::jsonb, now())
            """, orderId.toString(), properties.outbox().topic(), orderId.toString(), type, eventPayload);
    }

    private Map<String, Object> refundPayload(
        UUID refundId, UUID paymentId, PaymentRequests.Refund request, Map<String, ?> extra
    ) {
        java.util.LinkedHashMap<String, Object> payload = new java.util.LinkedHashMap<>();
        payload.put("refundId", refundId);
        payload.put("paymentId", paymentId);
        payload.put("orderId", request.orderId());
        if (request.sellerOrderId() != null) payload.put("sellerOrderId", request.sellerOrderId());
        payload.put("amountPaise", request.amountPaise());
        payload.putAll(extra);
        return payload;
    }

    private String object(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize payment audit data", exception);
        }
    }

    private JsonNode redact(JsonNode source) {
        JsonNode copy = source.deepCopy();
        redactNode(copy);
        return copy;
    }

    private void redactNode(JsonNode node) {
        if (node instanceof ObjectNode object) {
            List<String> sensitive = new java.util.ArrayList<>();
            object.fieldNames().forEachRemaining(name -> {
                String normalized = name.toLowerCase(java.util.Locale.ROOT);
                if (normalized.contains("card") || normalized.contains("token")
                    || normalized.contains("email") || normalized.contains("contact")
                    || normalized.contains("vpa") || normalized.contains("account")
                    || normalized.contains("phone") || normalized.contains("upi")) {
                    sensitive.add(name);
                }
            });
            object.remove(sensitive);
            object.fields().forEachRemaining(entry -> redactNode(entry.getValue()));
        } else if (node.isArray()) {
            node.forEach(this::redactNode);
        }
    }

    private String keyId() {
        // In stub mode there is no Razorpay key. Return the fixed stub key id so
        // the checkout response still has a key value for the browser test.
        return properties.stubMode()
            ? com.slicko.payment.gateway.StubPaymentGatewayClient.KEY_ID
            : properties.razorpay().keyId();
    }

    private void validateIdempotencyKey(String key) {
        if (key == null || key.isBlank() || key.length() > 64) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Idempotency-Key must contain 1 to 64 characters");
        }
    }

    private String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private String safeMethod(String method) {
        return method == null || method.isBlank() ? null : method.substring(0, Math.min(32, method.length()));
    }

    private String truncate(String value) {
        if (value == null || value.isBlank()) return "Gateway refund request failed";
        return value.substring(0, Math.min(255, value.length()));
    }

    private void acquireLock(String key) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            try (PreparedStatement statement = connection.prepareStatement(
                "SELECT pg_advisory_xact_lock(hashtext(?))")) {
                statement.setString(1, key);
                try (ResultSet ignored = statement.executeQuery()) {
                    if (!ignored.next()) throw new SQLException("Could not acquire idempotency lock");
                }
            }
            return null;
        });
    }

    private void validatePage(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED,
                "Page must be non-negative and size must be 1 to 100");
        }
    }

    private void requireOneOf(String value, String... allowed) {
        for (String candidate : allowed) if (candidate.equals(value)) return;
        throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Invalid status filter");
    }

    private static PaymentRow mapPayment(ResultSet rs, int row) throws SQLException {
        return new PaymentRow(
            rs.getObject("id", UUID.class), rs.getObject("order_id", UUID.class),
            rs.getObject("customer_auth_user_id", UUID.class), rs.getString("rzp_order_id"),
            rs.getString("rzp_payment_id"), rs.getLong("amount"), rs.getString("currency").trim(),
            rs.getString("status"), rs.getString("method"), instant(rs.getTimestamp("captured_at")),
            instant(rs.getTimestamp("failed_at")), rs.getString("failure_code"), rs.getString("failure_reason"),
            instant(rs.getTimestamp("created_at")), instant(rs.getTimestamp("expires_at")));
    }

    private static RefundRow mapRefund(ResultSet rs, int row) throws SQLException {
        return new RefundRow(
            rs.getObject("id", UUID.class), rs.getObject("payment_id", UUID.class), rs.getLong("amount"),
            rs.getString("status"), rs.getString("rzp_refund_id"), rs.getObject("order_id", UUID.class),
            rs.getObject("seller_order_id", UUID.class), instant(rs.getTimestamp("processed_at")));
    }

    private static Instant instant(Timestamp value) {
        return value == null ? null : value.toInstant();
    }

    private record PaymentRow(
        UUID id, UUID orderId, UUID customerId, String gatewayOrderId, String gatewayPaymentId,
        long amount, String currency, String status, String method, Instant capturedAt, Instant failedAt,
        String failureCode, String failureReason, Instant createdAt, Instant expiresAt
    ) {}

    private record RefundRow(
        UUID id, UUID paymentId, long amount, String status, String gatewayRefundId, UUID orderId,
        UUID sellerOrderId, Instant processedAt
    ) {}

    private record RefundRequestHash(
        UUID paymentId, UUID orderId, UUID sellerOrderId, long amountPaise, String reasonCode, String reason
    ) {}

    private record RetryRefund(
        UUID refundId, UUID paymentId, UUID orderId, UUID sellerOrderId, long amount, String reasonCode,
        String reason, String idempotencyKey, int attemptCount, String gatewayPaymentId
    ) {
        PaymentRequests.Refund request() {
            return new PaymentRequests.Refund(orderId, sellerOrderId, amount, reasonCode, reason);
        }
    }
}
