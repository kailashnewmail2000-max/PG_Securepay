package com.securepays.ag.core.TxnUtils;

import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

import org.springframework.http.ResponseEntity;

import com.securepays.ag.core.Bean.CustomerDetails;
import com.securepays.ag.core.Bean.PgDetailBean;
import com.securepays.ag.core.Bean.TransactionRequestBean;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;

public class TransactionValidator {

	// Regex Patterns
	private static final Pattern ALPHANUMERIC_PATTERN = Pattern.compile("^[a-zA-Z0-9_-]+$");
	private static final Pattern URL_PATTERN = Pattern.compile("^(http|https)://.+$");
	private static final Pattern CARD_PATTERN = Pattern.compile("^\\d{16}$");
	private static final Pattern CVV_PATTERN = Pattern.compile("^\\d{3}$");
	private static final Pattern MOBILE_PATTERN = Pattern.compile("^[6-9]\\d{9}$");
	private static final Pattern EMAIL_PATTERN = Pattern.compile("^[\\w._%+-]+@[\\w.-]+\\.[a-zA-Z]{2,}$");
	private static final Pattern NAME_PATTERN = Pattern.compile("^[a-zA-Z\\s'-]{1,50}$");
	private static final Pattern UPI_ID_PATTERN = Pattern.compile("^[\\w.\\-]+@[\\w]+$");

	/**
	 * @param request
	 * @param merchant
	 * @return
	 */
	public static CompletableFuture<ResponseEntity<Map<String, String>>> validateTransactionRequest(
			TransactionRequestBean request, Merchant merchant) {

		if (!isValidOrderNumber(request.getOrderNumber()))
			return badRequest("orderNumber", "Order number must be alphanumeric and <= 50 chars.");

		if (!isValidAmount(request.getAmount()))
			return badRequest("amount", "Amount must be a positive value.");

		if (!isValidUrl(request.getResponseUrl()))
			return badRequest("responseUrl", "Invalid URL format.");

		CustomerDetails customer = request.getCustomerDetails();
		if (!isValidName(customer.getCustomerFirstName()))
			return badRequest("customerFirstName", "Invalid first name.");

		if (!isValidName(customer.getCustomerLastName()))
			return badRequest("customerLastName", "Invalid last name.");

		if (!isValidMobileNumber(customer.getMobileNumber()))
			return badRequest("mobileNumber", "Mobile number must be 10 digits starting with 6-9.");

		if (!isValidEmail(customer.getEmailId()))
			return badRequest("emailId", "Invalid email format.");

		if ("2".equalsIgnoreCase(merchant.getIntegration_type_id())) {
			var paymentInfo = request.getPaymentInfo();
			if (paymentInfo == null)
				return badRequest("paymentInfo", "Payment details required.");
			return validateIntegrationType2(paymentInfo);
		}

		return CompletableFuture.completedFuture(
				ResponseEntity.ok(Map.of("status", "success", "message", "Transaction request is valid.")));
	}

	/**
	 * @param pg
	 * @return
	 */
	private static CompletableFuture<ResponseEntity<Map<String, String>>> validateIntegrationType2(PgDetailBean pg) {
		if (!isValidTransactionType(pg.getType()))
			return badRequest("type", "Must be PG_CHECKOUT or MERCHANT_CHECKOUT.");

		if (!isValidPaymode(pg.getPaymode()))
			return badRequest("paymode", "Invalid paymode. Options: CC, DC, UP, NB, WA.");

		return switch (pg.getPaymode().toUpperCase()) {
		case "CC", "DC" -> validateCardDetails(pg);
		case "UP" -> validateUpi(pg);
		case "WA" -> validateWallet(pg);
		case "NB" -> validateNetBanking(pg);
		default ->
			CompletableFuture.completedFuture(ResponseEntity.ok(Map.of("status", "success", "message", "Validated.")));
		};
	}

	/**
	 * @param pg
	 * @return
	 */
	private static CompletableFuture<ResponseEntity<Map<String, String>>> validateCardDetails(PgDetailBean pg) {
		String cardNumber = pg.getCardNumber();
		String cvv = pg.getCvv();
		String monthStr = pg.getExpiryMonth();
		String yearStr = pg.getExpiryYear();

		if (cardNumber == null || !CARD_PATTERN.matcher(cardNumber).matches())
			return badRequest("cardNumber", "Card number must be 16 digits.");

		if (!isValidCardNumber(cardNumber))
			return badRequest("cardNumber", "Invalid card number (Luhn check failed).");

		if (cvv == null || !CVV_PATTERN.matcher(cvv).matches())
			return badRequest("cvv", "CVV must be a 3-digit number.");

		try {
			int month = Integer.parseInt(monthStr);
			int year = Integer.parseInt(yearStr);
			if (month < 1 || month > 12)
				return badRequest("expiryMonth", "Expiry month must be 1–12.");
			if (YearMonth.of(year, month).isBefore(YearMonth.now()))
				return badRequest("expiryDate", "Card has expired.");
		} catch (Exception e) {
			return badRequest("expiryDate", "Expiry date must be valid integers.");
		}

		return CompletableFuture.completedFuture(ResponseEntity.ok(Map.of("status", "success")));
	}

	/**
	 * @param pg
	 * @return
	 */
	private static CompletableFuture<ResponseEntity<Map<String, String>>> validateUpi(PgDetailBean pg) {
		String upiMode = pg.getUpiPaymode();
		if (upiMode == null || upiMode.isBlank())
			return badRequest("upiPaymode", "UPI paymode is required.");

		if ("UPI_COLLECT".equalsIgnoreCase(upiMode)) {
			if (!isValidUpiId(pg.getUpiId()))
				return badRequest("upiId", "Invalid or missing UPI ID.");
		}

		return CompletableFuture.completedFuture(ResponseEntity.ok(Map.of("status", "success")));
	}

	/**
	 * @param pg
	 * @return
	 */
	private static CompletableFuture<ResponseEntity<Map<String, String>>> validateWallet(PgDetailBean pg) {
		if (pg.getMobileNumber() != null && !isValidMobileNumber(pg.getMobileNumber()))
			return badRequest("walletMobileNumber", "Invalid wallet mobile number.");
		if (pg.getBankCode() == null)
			return badRequest("wallet", "Wallet code is required.");
		return CompletableFuture.completedFuture(ResponseEntity.ok(Map.of("status", "success")));
	}

	/**
	 * @param pg
	 * @return
	 */
	private static CompletableFuture<ResponseEntity<Map<String, String>>> validateNetBanking(PgDetailBean pg) {
		if (pg.getBankName() != null && pg.getBankCode() == null)
			return badRequest("NetBanking", "Bank code is required when bank name is present.");
		return CompletableFuture.completedFuture(ResponseEntity.ok(Map.of("status", "success")));
	}

	// --- Utility Validators ---

	/**
	 * @param orderNumber
	 * @return
	 */
	private static boolean isValidOrderNumber(String orderNumber) {
		return orderNumber != null && !orderNumber.isBlank() && orderNumber.length() <= 50
				&& ALPHANUMERIC_PATTERN.matcher(orderNumber).matches();
	}

	/**
	 * @param amount
	 * @return
	 */
	private static boolean isValidAmount(BigDecimal amount) {
		return amount != null && amount.compareTo(BigDecimal.ZERO) > 0;
	}

	/**
	 * @param url
	 * @return
	 */
	private static boolean isValidUrl(String url) {
		return url != null && URL_PATTERN.matcher(url).matches();
	}

	/**
	 * @param type
	 * @return
	 */
	private static boolean isValidTransactionType(String type) {
		return "PG_CHECKOUT".equalsIgnoreCase(type) || "MERCHANT_CHECKOUT".equalsIgnoreCase(type)
				|| "PG_CHECKOUT_WITH_PAYMODE".equalsIgnoreCase(type);
	}

	/**
	 * @param paymode
	 * @return
	 */
	private static boolean isValidPaymode(String paymode) {
		return switch (paymode.toUpperCase()) {
		case "CC", "DC", "UP", "NB", "WA" -> true;
		default -> false;
		};
	}

	/**
	 * @param mobile
	 * @return
	 */
	private static boolean isValidMobileNumber(String mobile) {
		return mobile != null && MOBILE_PATTERN.matcher(mobile).matches();
	}

	/**
	 * @param name
	 * @return
	 */
	private static boolean isValidName(String name) {
		return name != null && NAME_PATTERN.matcher(name).matches();
	}

	/**
	 * @param upiId
	 * @return
	 */
	private static boolean isValidUpiId(String upiId) {
		return upiId != null && UPI_ID_PATTERN.matcher(upiId).matches();
	}

	/**
	 * @param email
	 * @return
	 */
	private static boolean isValidEmail(String email) {
		return email != null && EMAIL_PATTERN.matcher(email).matches();
	}

	/**
	 * @param cardNumber
	 * @return
	 */
	public static boolean isValidCardNumber(String cardNumber) {
		int sum = 0;
		boolean alternate = false;

		for (int i = cardNumber.length() - 1; i >= 0; i--) {
			int n = cardNumber.charAt(i) - '0';
			if (alternate) {
				n *= 2;
				if (n > 9)
					n -= 9;
			}
			sum += n;
			alternate = !alternate;
		}
		return (sum % 10 == 0);
	}

	/**
	 * @param field
	 * @param message
	 * @return
	 */
	private static CompletableFuture<ResponseEntity<Map<String, String>>> badRequest(String field, String message) {
		return CompletableFuture.completedFuture(
				ResponseEntity.badRequest().body(Map.of("status", "error", "field", field, "message", message)));
	}
}