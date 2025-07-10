package com.securepays.ag.core.TxnUtils;

import java.math.BigDecimal;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;

/**
 * Utility class to construct standardized payment responses for various pay
 * modes. Designed for high throughput systems (10M TPS ready).
 */
public final class GenericPaymentResponseWithPayment {

	private GenericPaymentResponseWithPayment() {
		// Utility class - no instantiation
	}

	/** Supported payment modes */
	public enum PayMode {
		CC, DC, NB, WA, QR, INTENT
	}

	/** Immutable record for payment data */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record PaymentData(@JsonProperty("paymentUrl") String paymentUrl,
			@JsonProperty("qrImageBase64") String qrImageBase64, @JsonProperty("intentUrl") String intentUrl) {
	}

	/** Immutable record for final payment response */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record PaymentResponse(@JsonProperty("orderNumber") String orderNumber,
			@JsonProperty("bankRef") String bankRef, @JsonProperty("txnRefNumber") String txnRefNumber,
			@JsonProperty("amount") BigDecimal amount, @JsonProperty("message") String message,
			@JsonProperty("paymentData") PaymentData paymentData) {
	}

	/** Immutable record for API response */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record ApiResponse<T>(@JsonProperty("status") String status, @JsonProperty("message") String message,
			@JsonProperty("data") T data) {
	}

	/**
	 * Constructs a successful payment response based on the payment mode.
	 */
	public static ApiResponse<PaymentResponse> buildPaymentResponse(PayMode payMode, String orderNumber, String bankRef,
			String txnRefNumber, BigDecimal amount, String basePaymentUrl, String qrImage, String intentDeepLink) {

		Objects.requireNonNull(payMode, "payMode must not be null");
		Objects.requireNonNull(orderNumber, "orderNumber must not be null");
		Objects.requireNonNull(amount, "amount must not be null");

		String paymentUrl = null;
		String qrBase64 = null;
		String intentUrl = null;
		String message;

		switch (payMode) {
		case CC, DC, NB, WA -> {
			paymentUrl = basePaymentUrl;
			message = "Redirect to payment URL";
		}
		case QR -> {
			qrBase64 = qrImage;
			message = "Scan the QR code to pay";
		}
		case INTENT -> {
			intentUrl = intentDeepLink;
			message = "Use intent to complete the payment";
		}
		default -> throw new IllegalArgumentException("Unsupported payment mode: " + payMode);
		}

		PaymentData paymentData = new PaymentData(paymentUrl, qrBase64, intentUrl);
		PaymentResponse paymentResponse = new PaymentResponse(orderNumber, bankRef, txnRefNumber, amount, message,
				paymentData);

		return new ApiResponse<>("success", "Payment processed successfully", paymentResponse);
	}

	/**
	 * Constructs an error payment response.
	 */
	public static ApiResponse<PaymentResponse> errorResponse(String message, Transaction_Request txnRequest) {
		String orderNumber = txnRequest.getOrder_no();
		BigDecimal amount = txnRequest.getAmount() != null ? txnRequest.getAmount() : BigDecimal.ZERO;

		PaymentResponse paymentResponse = new PaymentResponse(orderNumber, null, null, amount, message,
				new PaymentData(null, null, null));

		return new ApiResponse<>("error", message, paymentResponse);
	}

	// --- Add this method for JSON conversion ---

	private static final ObjectMapper mapper = new ObjectMapper()
			.setSerializationInclusion(JsonInclude.Include.NON_NULL)
			.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

	/**
	 * Converts any object (usually ApiResponse) to JSON string excluding nulls.
	 */
	public static String toJson(Object obj) {
		try {
			return mapper.writeValueAsString(obj);
		} catch (Exception e) {
			throw new RuntimeException("JSON serialization failed", e);
		}
	}

	public static String cleanResponse(final String rawJson) {
		try {
			final JsonNode root = mapper.readTree(rawJson);
			final String escapedResponse = root.path("response").asText(null);

			if (escapedResponse != null) {
				final JsonNode responseNode = mapper.readTree(escapedResponse);
				((ObjectNode) root).set("response", responseNode);
			}

			return mapper.writerWithDefaultPrettyPrinter().writeValueAsString(root);
		} catch (JsonProcessingException e) {
			throw new JsonRuntimeException("Failed to clean JSON response", e);
		}
	}

	/**
	 * Custom runtime exception for JSON processing errors.
	 */
	public static class JsonRuntimeException extends RuntimeException {
		public JsonRuntimeException(final String message, final Throwable cause) {
			super(message, cause);
		}
	}
}
