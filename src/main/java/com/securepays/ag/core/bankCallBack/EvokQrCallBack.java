package com.securepays.ag.core.bankCallBack;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.webhookConfig.TransactionWebhookSender;
import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.enums.SubStatus;
import com.securepays.ag.pgcommons.enums.TransactionStatus;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;
import com.securepays.ag.pgcommons.persistence.entityService.Transaction_RequestService;

@Controller
@RequestMapping("/transactions/v1")
public class EvokQrCallBack {

	private static final Logger LOGGER = LoggerFactory.getLogger(EvokQrCallBack.class);

	protected String getShortIdentifier() {
		return LOGGER.getName();
	}

	public final MongoDbUtils mongoDbUtils;

	public EvokQrCallBack(MongoDbUtils mongoDbUtils) {
		this.mongoDbUtils = mongoDbUtils;
	}

	@Autowired
	private Transaction_RequestService transactionRequestService;

	@Autowired
	private DaoServiceInternal daoServiceInternal;

	@Autowired
	private TransactionWebhookSender transactionWebhookSender;

	@RequestMapping(value = "/timePayUPIResponse", method = { RequestMethod.GET, RequestMethod.POST })
	public ResponseEntity<?> callBackResponse(HttpServletRequest request, HttpServletResponse response,
			HttpSession session) {

		LOGGER.info("EvokQrCallBack:::EvokQrCallBack:::START");

		// Log client information
		logClientInfo(request, LOGGER);

		String callBackResponse = readRequestPayload(request);
		Map<String, String> resNew = new HashMap<>();

		if (callBackResponse == null || callBackResponse.isEmpty()) {
			String message = (callBackResponse == null) ? "Error processing the callback." : "Empty callback response.";

			HttpStatus status = (callBackResponse == null) ? HttpStatus.INTERNAL_SERVER_ERROR : HttpStatus.BAD_REQUEST;

			resNew.put("status", "FAIL");
			resNew.put("message", message);

			if (callBackResponse != null && callBackResponse.isEmpty()) {
				LOGGER.warn("Callback response is empty");
			}

			return ResponseEntity.status(status).body(resNew);
		}

		try {
			LOGGER.info("Callback response: {}", callBackResponse);

			var responseMap = CommonsUtils.parseJson(callBackResponse.toString());
			var txnRef = responseMap.get("extTransactionId");

			var txnRequest = mongoDbUtils.getTransactionRequest(txnRef);
			if (txnRequest == null) {
				return createFailureResponse("Transaction request not found.");
			}

			var transactions = mongoDbUtils.fetchTransactions(txnRef);
			mongoDbUtils.insertTransactionResponse(transactions, callBackResponse.toString(), "CB");

			var transactionStatus = mongoDbUtils.getTransactionStatus(txnRequest.getMe_id(), txnRef);

			if (!isTransactionNotYetFinalized(transactionStatus)) {
				return createSuccessResponse("Callback processed successfully.");
			}

			processTransactionCallback(responseMap, txnRequest, transactions, transactionStatus);

		} catch (Exception e) {
			LOGGER.error("Error processing the callback: {}", e.getMessage());
			return createFailureResponse("Error processing the callback.");
		}

		return createSuccessResponse("Callback processed successfully.");
	}

	/**
	 * @param request
	 * @return
	 */
	private String readRequestPayload(HttpServletRequest request) {
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(request.getInputStream()))) {
			StringBuilder payload = new StringBuilder();
			String line;
			while ((line = reader.readLine()) != null) {
				payload.append(line);
			}
			return payload.toString();
		} catch (IOException e) {
			return null;
		}
	}

	/**
	 * @param request
	 * @param logger
	 */
	private void logClientInfo(HttpServletRequest request, Logger logger) {
		String ip = CommonsUtils.getRequestIp(request);
		String userAgent = CommonsUtils.getRequestUserAgent(request);
		logger.info("Client IP: {}", ip != null ? ip : "Unknown");
		logger.info("User-Agent: {}", userAgent != null ? userAgent : "Unknown");
	}

	/**
	 * @param transactionStatus
	 * @return
	 */
	private boolean isTransactionNotYetFinalized(Transaction_Status transactionStatus) {
		return transactionStatus.getSub_status().equals("05") || transactionStatus.getSub_status().equals("06")
				|| transactionStatus.getSub_status().equals("07") || transactionStatus.getSub_status().equals("08");
	}

	/**
	 * @param responseMap
	 * @param txnRequest
	 * @param transactions
	 * @param transactionStatus
	 * @throws Exception
	 */
	private void processTransactionCallback(Map<String, String> responseMap, Transaction_Request txnRequest,
			Transactions transactions, Transaction_Status transactionStatus) throws Exception {
		var pgRef = responseMap.get("txnId");
		mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Pending.toString(),
				SubStatus.VERIFICATION_RESPONSE_RECEIVED_FROM_PG_BANK.getSubStatusValue(), transactionStatus);

		var amount = responseMap.get("amount");
		var utrNumber = responseMap.get("rrn");
		var resultStatus = responseMap.get("status");
		var custName = responseMap.get("customerName");
		var custUpiId = responseMap.get("customer_vpa");
		var transAmount = new BigDecimal(amount);
		var tranAmountDb = transactions.getAmount().add(transactions.getSurcharge());

		if (custName != null && custUpiId != null) {

			txnRequest.setCust_name(custName);
			txnRequest.setPayment_instrument(custUpiId);

			daoServiceInternal.update(transactionRequestService, txnRequest.getId(), txnRequest, getShortIdentifier(),"core");

		}

		if (transAmount.compareTo(tranAmountDb) == 0) {

			if ("SUCCESS".equalsIgnoreCase(resultStatus) && !utrNumber.trim().isEmpty()) {

				mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Successful.toString(),
						SubStatus.SALE_REQUEST_PROCESSED.getSubStatusValue(), transactionStatus,
						"Response received from Bank", utrNumber);

				transactionWebhookSender.sendWebhook(transactions, transactionStatus);
			} else {

				LOGGER.info("EvokQrCallBack  Transaction are Pending :: " + txnRequest.getAg_ref());
			}
		} else {
			LOGGER.info("Amount mismatch for transaction: {}", txnRequest.getAg_ref());
			mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Failed.toString(),
					SubStatus.AMOUNT_MISMATCH.getSubStatusValue(), transactionStatus, "Response received from Bank",
					utrNumber);
		}
	}

	/**
	 * @param message
	 * @return
	 */
	private ResponseEntity<Map<String, String>> createSuccessResponse(String message) {
		var res = new HashMap<String, String>();
		res.put("status", "SUCCESS");
		res.put("message", message);
		LOGGER.info("Callback processed successfully.");
		return new ResponseEntity<>(res, HttpStatus.OK);
	}

	/**
	 * @param message
	 * @return
	 */
	private ResponseEntity<Map<String, String>> createFailureResponse(String message) {
		var res = new HashMap<String, String>();
		res.put("status", "FAIL");
		res.put("message", message);
		return new ResponseEntity<>(res, HttpStatus.INTERNAL_SERVER_ERROR);
	}

}
