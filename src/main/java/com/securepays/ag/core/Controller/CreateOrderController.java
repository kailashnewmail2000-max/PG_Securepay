package com.securepays.ag.core.Controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;

import javax.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.securepays.ag.core.Bean.TransactionRequestBean;
import com.securepays.ag.core.Bean.TransactionResponseBean;
import com.securepays.ag.core.TxnUtils.AESGCMEncryptor;
import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.core.TxnUtils.MerchantTxnUtilities;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.TxnUtils.OtherAPIsUtils;
import com.securepays.ag.core.TxnUtils.PaymentUtils;
import com.securepays.ag.core.TxnUtils.PricingUtils;
import com.securepays.ag.core.TxnUtils.TransactionValidator;
import com.securepays.ag.core.TxnUtils.Validations;
import com.securepays.ag.pgcommons.enums.SubStatus;
import com.securepays.ag.pgcommons.enums.TransactionStatus;
import com.securepays.ag.pgcommons.persistence.entity.Aggregator_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Tech_Config;
import com.securepays.ag.pgcommons.persistence.entity.PG_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Payment_Gateway;
import com.securepays.ag.pgcommons.persistence.entity.Reseller_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;
import com.securepays.ag.pgcommons.persistence.entity.Users;

/**
 * @author Avinash Kushwaha
 */
@CrossOrigin(value = "*")
@RestController
@RequestMapping("/api/v1/payments")
public class CreateOrderController {

	private static final Logger logger = LoggerFactory.getLogger(CreateOrderController.class);

	private static final String STATUS_DECLINE = "decline";
	private static final String STATUS_ERROR = "error";
	private static final String STATUS_SUCCESS = "success";

	private final MerchantTxnUtilities merchantTxnUtilities;
	private final Validations validations;
	private final OtherAPIsUtils otherAPIsUtils;
	private final MongoDbUtils mongoDbUtils;
	private final PricingUtils pricingUtils;
	private final PaymentUtils paymentUtils;

	private final ObjectMapper mapper = new ObjectMapper();

	/**
	 * @param merchantTxnUtilities
	 * @param validations
	 * @param otherAPIsUtils
	 * @param mongoDbUtils
	 * @param pricingUtils
	 */
	public CreateOrderController(MerchantTxnUtilities merchantTxnUtilities, Validations validations,
			OtherAPIsUtils otherAPIsUtils, MongoDbUtils mongoDbUtils, PricingUtils pricingUtils,
			PaymentUtils paymentUtils) {
		this.validations = validations;
		this.merchantTxnUtilities = merchantTxnUtilities;
		this.otherAPIsUtils = otherAPIsUtils;
		this.mongoDbUtils = mongoDbUtils;
		this.pricingUtils = pricingUtils;
		this.paymentUtils = paymentUtils;
	}

	/**
	 * @param paymentRequest
	 * @param request
	 * @param authorization
	 * @param ip
	 * @param domain
	 * @param channel
	 * @param fingerprint
	 * @param token
	 * @return
	 */
	@Async("taskExecutor")
	@PostMapping
	public CompletableFuture<ResponseEntity<?>> processPayment(@RequestBody TransactionRequestBean paymentRequest,
			HttpServletRequest request, @RequestHeader(value = "Authorization", required = false) String authorization,
			@RequestHeader(value = "X-IP", required = false) String ip,
			@RequestHeader(value = "X-domain", required = false) String domain,
			@RequestHeader(value = "X-channel", required = false) String channel,
			@RequestHeader(value = "X-Browser-Fingerprint", required = false) String fingerprint,
			@RequestHeader(value = "X-token", required = false) String token) {

		logger.info("create Request call..");
		String requestIP = null;
		try {
			requestIP = CommonsUtils.getRequestIp(request);
			String userAgent = CommonsUtils.getRequestUserAgent(request);
			logger.info("Client IP Address: " + (requestIP != null ? requestIP : "Unknown"));
			logger.info("User-Agent: " + (userAgent != null ? userAgent : "Unknown"));

		} catch (Exception e) {

		}

		try {

			List<String> missingHeaders = Validations.validateHeaders(authorization, ip, domain, channel, fingerprint,
					token);
			if (!missingHeaders.isEmpty()) {
				String missingHeadersMessage = "Missing or empty headers: " + String.join(", ", missingHeaders);
				return buildResponse(STATUS_ERROR, missingHeadersMessage);
			}

			logger.info(
					"Received payment request with headers => Authorization={}, X-Request-ID={}, X-IP={}, X-domain={}, X-channel={}, FingerPrint={}, X-token={}",
					authorization, ip, domain, channel, fingerprint, token);

			Users users = validations.checkUsersByToken(authorization);
			if (users == null) {
				return buildResponse(STATUS_ERROR, "Invalid or missing user details for Authorization token");
			}

			Merchant merchant = validations.checkMerchant(users);
			if (merchant == null) {
				return buildResponse(STATUS_ERROR, "Merchant is inactive or not found");
			}

			// Validate the transaction request
			CompletableFuture<ResponseEntity<Map<String, String>>> validateTxn = TransactionValidator
					.validateTransactionRequest(paymentRequest, merchant);
			if (!validateTxn.isCompletedExceptionally() && validateTxn.join().getStatusCode().is4xxClientError()) {
				return CompletableFuture.completedFuture(validateTxn.join());
			}

			if (!Validations.checkIpAndDomain(ip, domain, merchant)) {
				return buildResponse(STATUS_ERROR, "IP or domain is not valid or not whitelisted");
			}

			if (!Validations.checkSumValidate(paymentRequest, token)) {
				return buildResponse(STATUS_ERROR,
						"Invalid Token: The provided checksum/token does not match or is invalid.");
			}

			// Check for duplicate order number
			Transaction_Request txnRequestDuplicate = validations
					.checkDuplicateOrderNumber(paymentRequest.getOrderNumber(), users.getMe_id());
			if (txnRequestDuplicate != null) {
				return handleTransactionDeclineWithMessage(txnRequestDuplicate, "Duplicate Order Number");
			}
			String integrationTypeId = merchant.getIntegration_type_id();
			if ("2".equalsIgnoreCase(integrationTypeId)) {
				Payment_Gateway paymentGateway = validatePaymentGateway(paymentRequest, merchant);
				if (paymentGateway == null) {
					return buildResponse(STATUS_ERROR,
							"The provided bank code or wallet code is invalid. Please check and try again.");
				}

				Transaction_Request txnRequest = merchantTxnUtilities.createRequest(paymentRequest, merchant, requestIP,
						ip, channel, fingerprint, paymentGateway);
				if (txnRequest == null) {
					return saveAndRespondWithError("Something went wrong!");
				}

				Transaction_Status transactionStatus = merchantTxnUtilities.createtxnStatus(txnRequest,
						TransactionStatus.Pending.toString(), SubStatus.SALE_REQUEST_RECEIVED.getSubStatusValue(), "");
				if (transactionStatus == null) {
					return saveAndRespondWithError("Something went wrong!");
				}

				String velocityValidationResult = merchantTxnUtilities.velocityValidations(txnRequest, merchant);
				if (!"success".equalsIgnoreCase(velocityValidationResult)) {
					return handleTransactionDeclineWithMessage(txnRequest,
							"The transaction was declined. Please verify the Velocity and try again.");
				}

				Merchant_Fee_Structure meFeeStru = pricingUtils.validateMerchantFeeStructure(txnRequest);
				if (meFeeStru == null) {
					String messge = "merchant fee structure does not match our records";

					merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);

					return CompletableFuture.completedFuture(ResponseEntity.badRequest().body(Map.of("status",
							"decline", "message",
							"The merchant fee structure does not match our records. Please check the details or contact support for assistance.",
							"strategy",
							"Ensure that the merchant fee structure is correctly configured. If the issue persists, please reach out to our customer support team for further clarification or assistance.")));

				}

				Aggregator_Fee_Structure aggFeeStrue = pricingUtils.validateAggFeeStructure(txnRequest, merchant);
				if (aggFeeStrue == null) {
					String messge = "aggregator fee structure does not match our records";

					merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);
					return CompletableFuture.completedFuture(ResponseEntity.badRequest().body(Map.of("status",
							"decline", "message",
							"The aggregator fee structure does not match our records. Please check the details or contact support for assistance.",
							"strategy",
							"Ensure that the aggregator fee structure is correctly configured. If the issue persists, please reach out to our customer support team for further clarification or assistance.")));

				}
				PG_Fee_Structure pgFeeStru = pricingUtils.validatePGFeeStructure(txnRequest, merchant);
				if (pgFeeStru == null) {
					String messge = "pg fee structure does not match our records.";

					merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);
					return CompletableFuture.completedFuture(ResponseEntity.badRequest().body(Map.of("status",
							"decline", "message",
							"The pg fee structure does not match our records. Please check the details or contact support for assistance.",
							"strategy",
							"Ensure that the pg fee structure is correctly configured. If the issue persists, please reach out to our customer support team for further clarification or assistance.")));

				}
				if (merchant.getRe_id() != null && !merchant.getRe_id().equalsIgnoreCase("")) {
					Reseller_Fee_Structure reFeeStru = pricingUtils.validateReFeeStructure(txnRequest, merchant);
					if (reFeeStru == null) {
						String messge = "reseller fee structure does not match";

						merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);
						return CompletableFuture.completedFuture(ResponseEntity.badRequest().body(Map.of("status",
								"decline", "message",
								"The reseller fee structure does not match our records. Please check the details or contact support for assistance.",
								"strategy",
								"Ensure that the reseller fee structure is correctly configured. If the issue persists, please reach out to our customer support team for further clarification or assistance.")));

					}
				}

				BigDecimal totalAmountWithGst = new BigDecimal("00.00");

				BigDecimal fee = pricingUtils.getFeeValue(meFeeStru, txnRequest);

				if (merchant.isSurcharge_flag()) {

					Merchant_Tech_Config merchantTechConfig = mongoDbUtils.checkMerchantTechConfig(merchant);

					BigDecimal gstTax = pricingUtils.calculateGstTax(merchant, merchantTechConfig, txnRequest, fee);

					totalAmountWithGst = fee.add(gstTax).setScale(2, RoundingMode.HALF_UP);
				}
				Transactions transactions = merchantTxnUtilities.saveTransactions(txnRequest, fee, totalAmountWithGst);

				mongoDbUtils.updateTransactionStatus("", txnRequest, TransactionStatus.Pending.toString(),
						SubStatus.REQUEST_SENT_TO_PG_BANK.getSubStatusValue(), transactionStatus);

				if (!merchant.isSurcharge_flag() && (transactions.getFee().compareTo(txnRequest.getAmount()) == 1
						|| transactions.getFee().compareTo(txnRequest.getAmount()) == 0)) {

					String messge = "Merchant Fee should not be greater than or equal to amount. (Merchant fee is equal to or greater than transaction amount.";

					merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);
					return CompletableFuture.completedFuture(
							ResponseEntity.badRequest().body(Map.of("status", STATUS_DECLINE, "message", messge)));

				}

				String response = isCardPayment(transactions.getPaymode_id())
						? paymentUtils.processPaymentCard(txnRequest, transactions, transactionStatus, paymentGateway,
								null)
						: paymentUtils.processPayments(txnRequest, transactions, transactionStatus, paymentGateway);

				return CompletableFuture
						.completedFuture(buildSuccessResponse(paymentRequest.getOrderNumber(), response));

			} else if (isOneOf(integrationTypeId, "1", "3", "4")) {

				Transaction_Request txnRequest = merchantTxnUtilities.createRequest(paymentRequest, merchant, requestIP,
						ip, channel, fingerprint, null);

				Transaction_Status transactionStatus = merchantTxnUtilities.createtxnStatus(txnRequest,
						TransactionStatus.Pending.toString(), SubStatus.SALE_REQUEST_RECEIVED.getSubStatusValue(), "");
				if (transactionStatus == null) {
					return saveAndRespondWithError("Something went wrong!");
				}

				TransactionInfo txn = new TransactionInfo(txnRequest.getOrder_no(), txnRequest.getAg_ref(),
						txnRequest.getAmount(),
						"http://localhost:3000/checkout?token=" + getToken(txnRequest.getAg_ref()).get(), "GET");

				return CompletableFuture.completedFuture(
						buildSuccessResponse(paymentRequest.getOrderNumber(), mapper.writeValueAsString(txn)));

			}
			logger.info("Payload => OrderNumber={}, Amount={}, ResponseURL={}, WebhookURL={}",
					paymentRequest.getOrderNumber(), paymentRequest.getAmount(), paymentRequest.getResponseUrl(),
					paymentRequest.getWebhookUrl());

			return CompletableFuture.completedFuture(ResponseEntity.ok(Map.of("status", STATUS_SUCCESS, "message",
					"Payment processed", "orderNumber", paymentRequest.getOrderNumber())));

		} catch (Exception e) {
			logger.error("Error processing payment", e);
			return buildResponse(STATUS_ERROR, e.getMessage());

		} finally {
			MDC.clear();
		}

	}

	public record TransactionInfo(String orderNumber, String transactionRef, BigDecimal amount, String transactionUrl,
			String url) {
	}

	/**
	 * @param target
	 * @param options
	 * @return
	 */
	private static boolean isOneOf(String target, String... options) {
		if (target == null)
			return false;
		for (String option : options) {
			if (option.equalsIgnoreCase(target))
				return true;
		}
		return false;
	}

	/**
	 * @param paymodeId
	 * @return
	 */
	private boolean isCardPayment(String paymodeId) {
		return "CC".equalsIgnoreCase(paymodeId) || "DC".equalsIgnoreCase(paymodeId);
	}

	/**
	 * @param status
	 * @param message
	 * @return
	 */
	private CompletableFuture<ResponseEntity<?>> buildResponse(String status, String message) {
		return CompletableFuture
				.completedFuture(ResponseEntity.badRequest().body(Map.of("status", status, "message", message)));
	}

	/**
	 * @param message
	 * @return
	 */
	private CompletableFuture<ResponseEntity<?>> saveAndRespondWithError(String message) {
		return CompletableFuture
				.completedFuture(ResponseEntity.badRequest().body(Map.of("status", STATUS_ERROR, "message", message)));
	}

	/**
	 * @param txnRequest
	 * @param message
	 * @return
	 */
	private CompletableFuture<ResponseEntity<?>> handleTransactionDeclineWithMessage(Transaction_Request txnRequest,
			String message) {
		TransactionResponseBean response = otherAPIsUtils.commonConfigurationResponse(txnRequest, message);
		merchantTxnUtilities.saveTransactionDecline(txnRequest, message);
		return CompletableFuture.completedFuture(ResponseEntity.ok()
				.body(Map.of("status", STATUS_DECLINE, "message", message, "data", Map.of("transaction", response))));
	}

	/**
	 * @param paymentRequest
	 * @param merchant
	 * @return
	 */
	private Payment_Gateway validatePaymentGateway(TransactionRequestBean paymentRequest, Merchant merchant) {
		if (merchant.getIntegration_type_id().equalsIgnoreCase("2")) {
			return mongoDbUtils.findPaymentGateway(paymentRequest.getPaymentInfo().getBankCode());
		}
		return null;
	}

	private ResponseEntity<Map<String, Object>> buildSuccessResponse(String orderNumber, String response) {
		return ResponseEntity.ok(Map.of("status", STATUS_SUCCESS, "message", "Payment processed", "orderNumber",
				orderNumber, "response", response));
	}

	/**
	 * @param value
	 * @return
	 */
	public static Optional<String> getToken(String value) {
		try {
			if (value == null || value.isBlank()) {
				logger.warn("Input value is null or blank.");
				return Optional.empty();
			}

			String encrypted = AESGCMEncryptor.encrypt(value);
			String encoded = URLEncoder.encode(encrypted, StandardCharsets.UTF_8);

			return Optional.of(encoded);
		} catch (Exception e) {
			logger.warn("Error generating token: " + e.getMessage());
			return Optional.empty();
		}
	}
}
