package com.securepays.ag.core.Controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Base64;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.google.gson.JsonObject;
import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.TxnUtils.PricingUtils;
import com.securepays.ag.core.TxnUtils.TransactionValidator;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Tech_Config;
import com.securepays.ag.pgcommons.persistence.entity.Pg_Card_Bin;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;
import com.securepays.ag.pgcommons.utils.PayGateCryptoUtils;

@RestController
@CrossOrigin(origins = "*")

@RequestMapping("/api/v1")
public class CommonController {

	private static final Logger logger = LoggerFactory.getLogger(CommonController.class);

	@Value("${internalKey}")
	private String internalKey;

	private final MongoDbUtils mongoDbUtils;
	private final PricingUtils pricingUtils;

	public CommonController(MongoDbUtils mongoDbUtils, PricingUtils pricingUtils) {
		this.mongoDbUtils = mongoDbUtils;
		this.pricingUtils = pricingUtils;
	}

	// ======= DTOs =======
	public record AgRefRequest(String txnRef) {
	}

	public record CardBinRequest(String bin) {
	}

	public record CardInfoResponse(String cardType, String cardCategory) {
	}

	public record SurchargeRequest(String meid, String txnRef, BigDecimal amount) {
	}

	public record SurchargeResponse(String meid, String txnRef, BigDecimal amount, BigDecimal fee,
			BigDecimal surchargeAmount, BigDecimal tax, BigDecimal totalAmount) {
	}

	public record ErrorResponse(String status, String message) {
	}

	public record CardValidationRequest(String cardNumber) {
	}

	public record CardValidationResponse(boolean valid, String message) {
	}

	public record UpiValidationRequest(String upiId) {
	}

	public record UpiValidationResponse(boolean valid, String message) {
	}

	private static final Pattern UPI_PATTERN = Pattern.compile("^[\\w.-]{2,256}@[\\w]{2,64}$");

	private static final class Status {
		static final String FAILURE = "FAILURE";
		static final String INVALID = "INVALID";
	}

	@PostMapping(value = "/upiStatusCheck", consumes = "application/json", produces = "application/json")
	public ResponseEntity<String> upiStatusCheck(@RequestBody AgRefRequest request) {
		try {
			String agRefEncoded = request.txnRef();
			String decryptedAgRef;

			try {
				byte[] decodedBytes = Base64.getDecoder().decode(agRefEncoded);
				decryptedAgRef = PayGateCryptoUtils.decrypt(new String(decodedBytes), internalKey);
			} catch (Exception e) {
				logger.warn("Invalid Base64 or decryption error", e);
				return ResponseEntity.badRequest().body("{\"status\":\"INVALID_REF\"}");
			}

			logger.info("Status Check API called");

			Transaction_Status transactionStatus = mongoDbUtils.fetchTransactionStatus(decryptedAgRef);
			JsonObject output = new JsonObject();

			String status = transactionStatus != null ? transactionStatus.getStatus() : null;
			switch (status != null ? status.toUpperCase() : "") {
			case "SUCCESSFUL" -> output.addProperty("status", "SUCCESS");
			case "FAILED" -> output.addProperty("status", "FAIL");
			case "REJECTED" -> output.addProperty("status", "REJECTED");
			case "EXPIRED" -> output.addProperty("status", "EXPIRED");
			default -> output.addProperty("status", "PENDING");
			}

			return ResponseEntity.ok(output.toString());

		} catch (Exception e) {
			logger.error("Error during UPI status check", e);
			return ResponseEntity.internalServerError()
					.body("{\"status\":\"ERROR\",\"message\":\"Internal server error\"}");
		}
	}

	@PostMapping(value = "/checkCardBin", consumes = "application/json", produces = "application/json")
	public ResponseEntity<CardInfoResponse> checkCardBin(@RequestBody CardBinRequest request) {
		String bin = request.bin();

		if (bin == null || bin.length() < 6 || !bin.matches("\\d+")) {
			return ResponseEntity.badRequest().body(new CardInfoResponse(Status.INVALID, Status.INVALID));
		}

		Pg_Card_Bin cardBin = mongoDbUtils.getCardBin(bin);

		if (cardBin == null) {
			return ResponseEntity.status(HttpStatus.NOT_FOUND)
					.body(new CardInfoResponse(Status.INVALID, Status.INVALID));
		}

		String cardType = cardBin.getCard_type_id();
		String cardCategory = getCardType(cardBin.getScheme_id());

		logger.info("BIN {} resolved to Type: {}, Category: {}", bin, cardType, cardCategory);

		return ResponseEntity.ok(new CardInfoResponse(cardType, cardCategory));
	}

	@PostMapping(value = "/calculateSurcharge", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<?> calculateSurcharge(@RequestBody SurchargeRequest request) {
		try {
			var validationError = validateRequest(request);
			if (validationError != null) {
				return ResponseEntity.badRequest().body(validationError);
			}

			String txnRef = request.txnRef();
			String meid = request.meid();
			BigDecimal amount = request.amount().setScale(2, RoundingMode.HALF_UP);

			Transactions txn = mongoDbUtils.fetchTransactions(txnRef);
			if (txn == null) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND)
						.body(new ErrorResponse(Status.FAILURE, "Transaction not found"));
			}

			Merchant merchant = mongoDbUtils.findMerchant(meid);

			BigDecimal fee = BigDecimal.ZERO;
			BigDecimal gst = BigDecimal.ZERO;
			BigDecimal surcharge = BigDecimal.ZERO;
			BigDecimal total = amount;

			if (merchant.isSurcharge_flag()) {
				Transaction_Request txnRequest = mongoDbUtils.getTransactionRequest(txnRef);
				Merchant_Fee_Structure feeStructure = pricingUtils.validateMerchantFeeStructure(txnRequest);
				fee = pricingUtils.getFeeValue(feeStructure, txnRequest);
				Merchant_Tech_Config techConfig = mongoDbUtils.checkMerchantTechConfig(merchant);
				gst = pricingUtils.calculateGstTax(merchant, techConfig, txnRequest, fee);
				surcharge = fee.add(gst).setScale(2, RoundingMode.HALF_UP);
				total = amount.add(surcharge).setScale(2, RoundingMode.HALF_UP);
			}

			SurchargeResponse response = new SurchargeResponse(meid, txnRef, amount, fee, surcharge, gst, total);

			return ResponseEntity.ok(response);

		} catch (Exception e) {
			logger.error("Error calculating surcharge", e);
			return ResponseEntity.internalServerError()
					.body(new ErrorResponse(Status.FAILURE, "Internal error occurred"));
		}
	}

	@PostMapping(value = "/cardValidate", consumes = "application/json", produces = "application/json")
	public ResponseEntity<CardValidationResponse> validateCard(@RequestBody CardValidationRequest request) {
		try {
			String cardNumber = request.cardNumber();

			if (cardNumber == null || !cardNumber.matches("\\d+")) {
				return ResponseEntity.badRequest()
						.body(new CardValidationResponse(false, "Invalid input. Only digits are allowed."));
			}

			if (cardNumber.length() < 13 || cardNumber.length() > 19) {
				return ResponseEntity.badRequest()
						.body(new CardValidationResponse(false, "Card number must be between 13 and 19 digits."));
			}

			boolean isValid = TransactionValidator.isValidCardNumber(cardNumber);
			return ResponseEntity.ok(
					new CardValidationResponse(isValid, isValid ? "Card number is valid." : "Card number is invalid."));

		} catch (Exception e) {
			logger.error("Card validation error", e);
			return ResponseEntity.internalServerError()
					.body(new CardValidationResponse(false, "An unexpected error occurred: " + e.getMessage()));
		}
	}

	@PostMapping(value = "/validateUpiId", consumes = "application/json", produces = "application/json")
	public ResponseEntity<?> validateUpiId(@RequestBody UpiValidationRequest request) {
		String upiId = request.upiId();

		if (upiId == null || upiId.isBlank()) {
			return ResponseEntity.badRequest().body(new UpiValidationResponse(false, "UPI ID is required"));
		}

		boolean isValid = UPI_PATTERN.matcher(upiId).matches();

		String message = isValid ? "Valid UPI ID" : "Invalid UPI ID";
		logger.info("UPI ID Validation: {} - {}", upiId, message);

		return ResponseEntity.ok(new UpiValidationResponse(isValid, message));
	}

	/**
	 * @param request
	 * @return
	 */
	private ErrorResponse validateRequest(SurchargeRequest request) {
		if (isNullOrBlank(request.meid())) {
			return new ErrorResponse(Status.FAILURE, "Missing meid");
		}
		if (isNullOrBlank(request.txnRef())) {
			return new ErrorResponse(Status.FAILURE, "Missing txnRef");
		}
		if (request.amount() == null || request.amount().compareTo(BigDecimal.ZERO) <= 0) {
			return new ErrorResponse(Status.FAILURE, "Invalid amount");
		}
		return null;
	}

	/**
	 * @param value
	 * @return
	 */
	private boolean isNullOrBlank(String value) {
		return value == null || value.isBlank();
	}

	/**
	 * @param code
	 * @return
	 */
	public static String getCardType(int code) {
		return switch (code) {
		case 1 -> "VISA";
		case 2 -> "MASTERCARD";
		case 3 -> "AMEX";
		case 4 -> "JCB";
		case 5 -> "MAESTRO";
		case 6 -> "RUPAY";
		case 7 -> "NA";
		case 8 -> "DISCOVER";
		case 9 -> "VISA OFF US";
		case 10 -> "MASTERCARD OFF US";
		case 11 -> "MAESTRO OFF US";
		case 12 -> "RUPAY OFF US";
		case 13 -> "DINERS OFF US";
		case 14 -> "Amex";
		default -> "UNKNOWN";
		};
	}

}
