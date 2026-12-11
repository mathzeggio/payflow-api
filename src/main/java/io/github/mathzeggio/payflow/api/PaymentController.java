package io.github.mathzeggio.payflow.api;

import io.github.mathzeggio.payflow.domain.Money;
import io.github.mathzeggio.payflow.domain.PaymentStatus;
import io.github.mathzeggio.payflow.service.CreatePaymentCommand;
import io.github.mathzeggio.payflow.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PagedModel;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/payments")
@Tag(name = "Payments", description = "Idempotent, event-driven payment processing")
public class PaymentController {

    private final PaymentService service;

    public PaymentController(PaymentService service) {
        this.service = service;
    }

    @Operation(summary = "Create a payment (idempotent)",
            description = """
                    Requires an Idempotency-Key header. Retrying with the same key and the \
                    same payload returns the original payment (200, Idempotency-Replayed: true) \
                    instead of charging twice. Reusing the key with a different payload returns 409.""")
    @PostMapping
    public ResponseEntity<PaymentResponse> create(
            @Parameter(description = "Client-generated unique key for this payment attempt",
                    example = "9f1c2a3b-0000-4000-8000-000000000001", required = true)
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreatePaymentRequest request) {

        if (idempotencyKey.isBlank() || idempotencyKey.length() > 128) {
            throw new IllegalArgumentException("Idempotency-Key must be 1-128 characters");
        }
        if (request.payerId().equals(request.payeeId())) {
            throw new IllegalArgumentException("payerId and payeeId must differ");
        }

        var command = new CreatePaymentCommand(
                request.payerId(),
                request.payeeId(),
                Money.ofDecimal(request.amount(), request.currency()),
                request.description());

        PaymentService.CreateResult result = service.create(idempotencyKey, command);
        PaymentResponse body = PaymentResponse.from(result.payment());

        if (result.replayed()) {
            return ResponseEntity.ok()
                    .header("Idempotency-Replayed", "true")
                    .body(body);
        }
        return ResponseEntity
                .created(URI.create("/api/v1/payments/" + body.id()))
                .body(body);
    }

    @Operation(summary = "Get a payment by id")
    @GetMapping("/{id}")
    public PaymentResponse getById(@PathVariable UUID id) {
        return PaymentResponse.from(service.getById(id));
    }

    @Operation(summary = "List payments, optionally filtered by status")
    @GetMapping
    public PagedModel<PaymentResponse> list(
            @RequestParam(required = false) PaymentStatus status,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return new PagedModel<>(service.list(status, pageable).map(PaymentResponse::from));
    }
}
