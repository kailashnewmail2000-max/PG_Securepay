package com.securepays.ag.core.Controller;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;


import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.securepays.ag.core.Bean.PaymentBoxBean;
import com.securepays.ag.core.Bean.ProcessPaymentBean;
import com.securepays.ag.core.Bean.TransactionResponseBean;
import com.securepays.ag.core.TxnUtils.AESGCMEncryptor;
import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.core.TxnUtils.MerchantTxnUtilities;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.TxnUtils.OtherAPIsUtils;
import com.securepays.ag.core.TxnUtils.PaymentPageConfigUtils;
import com.securepays.ag.core.TxnUtils.PaymentUtils;
import com.securepays.ag.core.TxnUtils.PricingUtils;
import com.securepays.ag.pgcommons.enums.SubStatus;
import com.securepays.ag.pgcommons.enums.TransactionStatus;
import com.securepays.ag.pgcommons.persistence.entity.Aggregator;
import com.securepays.ag.pgcommons.persistence.entity.Aggregator_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Tech_Config;
import com.securepays.ag.pgcommons.persistence.entity.PG_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.PaymentPage_Configuration;
import com.securepays.ag.pgcommons.persistence.entity.Payment_Gateway;
import com.securepays.ag.pgcommons.persistence.entity.Reseller_Fee_Structure;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;
import com.securepays.ag.pgcommons.utils.PayGateCryptoUtils;

@CrossOrigin(value = "*")
@RestController
@RequestMapping("/api/v1/payments")
public class ProcessPaymentController {
	private static final Logger logger = LoggerFactory.getLogger(ProcessPaymentController.class);
	@Value("${internalKey}")
	private String internal_key;
	private final int timeOut = 16 * 60;

	private final MongoDbUtils mongoDbUtils;

	private final MerchantTxnUtilities merchantTxnUtilities;
	private final OtherAPIsUtils otherAPIsUtils;
	private final PricingUtils pricingUtils;

	private final PaymentUtils paymentUtils;

	public ProcessPaymentController(MongoDbUtils mongoDbUtils, MerchantTxnUtilities merchantTxnUtilities,
			OtherAPIsUtils otherAPIsUtils, PricingUtils pricingUtils, PaymentUtils paymentUtils) {
		this.mongoDbUtils = mongoDbUtils;
		this.merchantTxnUtilities = merchantTxnUtilities;
		this.otherAPIsUtils = otherAPIsUtils;
		this.pricingUtils = pricingUtils;
		this.paymentUtils = paymentUtils;
	}

	public record PayloadWrapper(String payload, String meId) {
	}

	private final Map<String, String> map = new ConcurrentHashMap<>();

	private static final String STATUS_DECLINE = "decline";
	private static final String STATUS_ERROR = "error";
	private static final String STATUS_SUCCESS = "success";

	@Async("taskExecutor")
	@PostMapping("/checkPay")
	public CompletableFuture<ResponseEntity<Object>> checkPayment(@RequestParam String token,
			HttpServletRequest request) {

		try {
			String ip = CommonsUtils.getRequestIp(request);
			String userAgent = CommonsUtils.getRequestUserAgent(request);
			logger.info("Client IP Address: " + (ip != null ? ip : "Unknown"));
			logger.info("User-Agent: " + (userAgent != null ? userAgent : "Unknown"));

		} catch (Exception e) {

		}
		logger.info("checkPayment called .......");
		if (token == null || token.isBlank()) {
			return CompletableFuture.completedFuture(buildErrorResponse("Invalid or missing transaction token"));
		}

		return CompletableFuture.supplyAsync(() -> processPaymentCheck(token))
				.completeOnTimeout(buildErrorResponse("Request timed out"), timeOut, TimeUnit.SECONDS)
				.exceptionally(ex -> buildErrorResponse("Error processing request: " + ex.getMessage()));
	}

	/**
	 * @param token
	 * @return
	 */
	private ResponseEntity<Object> processPaymentCheck(String token) {
		try {
			//String value = URLDecoder.decode(token, StandardCharsets.UTF_8); 
			String agRef = AESGCMEncryptor.decrypt(token);
			if (agRef == null || agRef.isBlank()) {
				return buildErrorResponse("Invalid or missing transaction token");
			}

			Transaction_Request transactionRequest = mongoDbUtils.getTransactionRequest(agRef);
			if (transactionRequest == null) {
				return buildErrorResponse("Transaction not found");
			}

			Merchant merchant = mongoDbUtils.findMerchant(transactionRequest.getMe_id());
			if (merchant == null) {
				return buildErrorResponse("Merchant not found");
			}

			Aggregator aggregator = mongoDbUtils.findAggregator(merchant);
			List<Merchant_Fee_Structure> feeList = mongoDbUtils.checkMerchantFee(transactionRequest);

			PaymentPage_Configuration paymentBox = Optional.ofNullable(mongoDbUtils.getPaymentBoxDesign(merchant))
					.orElseGet(() -> mongoDbUtils.getDefaultPaymentBoxDesign(merchant));

			PaymentBoxBean response = PaymentPageConfigUtils.getPaymnetBoxResponse(aggregator, feeList, paymentBox,
					transactionRequest, merchant);

			map.put(response.getMeId(), response.getKey());

			return ResponseEntity.ok(Map.of("status", STATUS_SUCCESS, "response", response));

		} catch (Exception ex) {
			return buildErrorResponse("Internal error: " + ex.getMessage());
		}

	}

	@Async("taskExecutor")
	@PostMapping("/processPayNow")
	public CompletableFuture<ResponseEntity<Object>> receiveTransaction(@RequestBody PayloadWrapper payloadWrapper) {
		logger.info("processPayNow called .......");
		return CompletableFuture.supplyAsync(() -> processTransaction(payloadWrapper))
				.completeOnTimeout(buildErrorResponse("Transaction processing timed out"), timeOut, TimeUnit.SECONDS)
				.exceptionally(ex -> {
					logger.error("Unhandled exception", ex);
					return buildErrorResponse("Unexpected error: " + ex.getMessage());
				});
	}

	private ResponseEntity<Object> processTransaction(PayloadWrapper payloadWrapper) {
		try {

			String key = map.get(payloadWrapper.meId);
			if (key == null) {
				return buildErrorResponse("Missing decryption key for merchant.");
			}

			String decryptedJson = PayGateCryptoUtils.decrypt(payloadWrapper.payload(), key);
			ObjectMapper mapper = new ObjectMapper();
			ProcessPaymentBean transaction = mapper.readValue(decryptedJson, ProcessPaymentBean.class);
			if (transaction == null || transaction.getOrderNumber() == null || transaction.getOrderNumber().isBlank()
					|| transaction.getAmount() == null || transaction.getAmount().doubleValue() <= 0) {

				return buildErrorResponse("Invalid or incomplete transaction data");
			}

			return validateAndProcess(transaction);

		} catch (Exception e) {
			// TODO: handle exception
			logger.error("Transaction processing failed", e);
			return buildErrorResponse("Error processing transaction: " + e.getMessage());
		}

	}

	/**
	 * @param transaction
	 * @return
	 * @throws ClassNotFoundException
	 */
	private ResponseEntity<Object> validateAndProcess(ProcessPaymentBean transaction) throws ClassNotFoundException {

		Transaction_Request txnRequest = mongoDbUtils.getTransactionRequest(transaction.getTransactionRefNumber());
		if (txnRequest != null) {
			txnRequest.setPg_id(transaction.getPgId());
			txnRequest.setPaymode_id(transaction.getPayMode());
			txnRequest.setPg_code(transaction.getPgCode());

			Transaction_Request txnRequestUpdaetd = merchantTxnUtilities.updateTransactionRequest(txnRequest);

			Payment_Gateway paymentGateway = mongoDbUtils.findPaymentGateway(String.valueOf(txnRequest.getPg_code()));
			if (paymentGateway == null) {
				return buildErrorResponse(
						"The provided bank code or wallet code is invalid. Please check and try again.");
			}
			Merchant merchant = mongoDbUtils.findMerchant(txnRequestUpdaetd.getMe_id());

			String velocityValidationResult = merchantTxnUtilities.velocityValidations(txnRequest, merchant);
			if (!"success".equalsIgnoreCase(velocityValidationResult)) {
				return handleTransactionDeclineWithMessage(txnRequest,
						"The transaction was declined. Please verify the Velocity and try again.");
			}

			Merchant_Fee_Structure meFeeStru = pricingUtils.validateMerchantFeeStructure(txnRequest);
			if (meFeeStru == null) {
				String messge = "merchant fee structure does not match our records";

				merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);

				return ResponseEntity.badRequest().body(Map.of("status", "decline", "message",
						"The merchant fee structure does not match our records. Please check the details or contact support for assistance.",
						"strategy",
						"Ensure that the merchant fee structure is correctly configured. If the issue persists, please reach out to our customer support team for further clarification or assistance."));

			}

			Aggregator_Fee_Structure aggFeeStrue = pricingUtils.validateAggFeeStructure(txnRequest, merchant);
			if (aggFeeStrue == null) {
				String messge = "aggregator fee structure does not match our records";

				merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);
				return ResponseEntity.badRequest().body(Map.of("status", "decline", "message",
						"The aggregator fee structure does not match our records. Please check the details or contact support for assistance.",
						"strategy",
						"Ensure that the aggregator fee structure is correctly configured. If the issue persists, please reach out to our customer support team for further clarification or assistance."));

			}
			PG_Fee_Structure pgFeeStru = pricingUtils.validatePGFeeStructure(txnRequest, merchant);
			if (pgFeeStru == null) {
				String messge = "pg fee structure does not match our records.";

				merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);
				return ResponseEntity.badRequest().body(Map.of("status", "decline", "message",
						"The pg fee structure does not match our records. Please check the details or contact support for assistance.",
						"strategy",
						"Ensure that the pg fee structure is correctly configured. If the issue persists, please reach out to our customer support team for further clarification or assistance."));

			}
			if (merchant.getRe_id() != null && !merchant.getRe_id().equalsIgnoreCase("")) {
				Reseller_Fee_Structure reFeeStru = pricingUtils.validateReFeeStructure(txnRequest, merchant);
				if (reFeeStru == null) {
					String messge = "reseller fee structure does not match";

					merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);
					return ResponseEntity.badRequest().body(Map.of("status", "decline", "message",
							"The reseller fee structure does not match our records. Please check the details or contact support for assistance.",
							"strategy",
							"Ensure that the reseller fee structure is correctly configured. If the issue persists, please reach out to our customer support team for further clarification or assistance."));

				}
			}

			BigDecimal totalAmountWithGst = new BigDecimal("00.00");

			BigDecimal fee = pricingUtils.getFeeValue(meFeeStru, txnRequest);

			Merchant_Tech_Config merchantTechConfig = mongoDbUtils.checkMerchantTechConfig(merchant);

			BigDecimal gstTax = pricingUtils.calculateGstTax(merchant, merchantTechConfig, txnRequest, fee);

			totalAmountWithGst = fee.add(gstTax).setScale(2, RoundingMode.HALF_UP);

			Transactions transactions = merchantTxnUtilities.saveTransactions(txnRequest, fee, totalAmountWithGst);
			Transaction_Status transactionStatus = mongoDbUtils.getTransactionStatus(txnRequest.getMe_id(),
					txnRequest.getAg_ref());

			mongoDbUtils.updateTransactionStatus("", txnRequest, TransactionStatus.Pending.toString(),
					SubStatus.REQUEST_SENT_TO_PG_BANK.getSubStatusValue(), transactionStatus);

			if (!merchant.isSurcharge_flag() && (transactions.getFee().compareTo(txnRequest.getAmount()) == 1
					|| transactions.getFee().compareTo(txnRequest.getAmount()) == 0)) {

				String messge = "Merchant Fee should not be greater than or equal to amount. (Merchant fee is equal to or greater than transaction amount.";

				merchantTxnUtilities.saveTransactionDecline(txnRequest, messge);
				return ResponseEntity.badRequest().body(Map.of("status", STATUS_DECLINE, "message", messge));

			}

			String response = isCardPayment(transactions.getPaymode_id())
					? paymentUtils.processPaymentCard(txnRequest, transactions, transactionStatus, paymentGateway, null)
					: paymentUtils.processPayments(txnRequest, transactions, transactionStatus, paymentGateway);

			return ResponseEntity.ok(
					Map.of("status", STATUS_SUCCESS, "orderNumber", txnRequest.getOrder_no(), "response", response));

		}

		return ResponseEntity.ok(Map.of("status", STATUS_SUCCESS, "response", transaction));

	}

	/**
	 * @param paymodeId
	 * @return
	 */
	private boolean isCardPayment(String paymodeId) {
		return "CC".equalsIgnoreCase(paymodeId) || "DC".equalsIgnoreCase(paymodeId);
	}

	/**
	 * @param message
	 * @return
	 */
	private ResponseEntity<Object> buildErrorResponse(String message) {
		return ResponseEntity.badRequest().body(Map.of("status", STATUS_ERROR, "message", message));
	}

	/**
	 * @param txnRequest
	 * @param message
	 * @return
	 */
	private ResponseEntity<Object> handleTransactionDeclineWithMessage(Transaction_Request txnRequest, String message) {
		TransactionResponseBean response = otherAPIsUtils.commonConfigurationResponse(txnRequest, message);
		merchantTxnUtilities.saveTransactionDecline(txnRequest, message);
		return ResponseEntity.ok()
				.body(Map.of("status", STATUS_DECLINE, "message", message, "data", Map.of("transaction", response)));
	}

}
