package com.securepays.ag.core.bankCallBack;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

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
import com.securepays.ag.pgcommons.enums.SubStatus;
import com.securepays.ag.pgcommons.enums.TransactionStatus;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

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
	private TransactionWebhookSender transactionWebhookSender;

	@RequestMapping(value = "/timePayUPIResponse", method = { RequestMethod.GET,
			RequestMethod.POST }, headers = "Accept=application/json")
	public ResponseEntity<Map<String, String>> callBackResponse(HttpServletRequest request,
			HttpServletResponse response, HttpSession session) {

		LOGGER.info("EvokQrCallBack:::START");
		try {
			String ip = CommonsUtils.getRequestIp(request);
			String userAgent = CommonsUtils.getRequestUserAgent(request);
			LOGGER.info("Client IP Address: " + (ip != null ? ip : "Unknown"));
			LOGGER.info("User-Agent: " + (userAgent != null ? userAgent : "Unknown"));

		} catch (Exception e) {
			
		}

		var res = new HashMap<String, String>();
		StringBuilder callBackResponse = new StringBuilder();

		// Read the callback response
		if (!readCallbackResponse(request, callBackResponse)) {
			res.put("status", "FAIL");
			res.put("message", "Error processing the callback.");
			return new ResponseEntity<>(res, HttpStatus.INTERNAL_SERVER_ERROR);
		}

		if (callBackResponse.length() == 0) {
			res.put("status", "FAIL");
			res.put("message", "Empty callback response.");
			LOGGER.warn("Callback response is empty: " + res);
			return new ResponseEntity<>(res, HttpStatus.BAD_REQUEST);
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

			if (isTransactionNotYetFinalized(transactionStatus)) {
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
	 * @param callBackResponse
	 * @return
	 */
	private boolean readCallbackResponse(HttpServletRequest request, StringBuilder callBackResponse) {
		try (var reader = new BufferedReader(new InputStreamReader(request.getInputStream()))) {
			String line;
			while ((line = reader.readLine()) != null) {
				callBackResponse.append(line);
			}
			return true;
		} catch (IOException e) {
			LOGGER.error("Error reading callback response: {}", e.getMessage());
			return false;
		}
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

		var transAmount = new BigDecimal(amount);
		var tranAmountDb = transactions.getAmount().add(transactions.getSurcharge());

		if (transAmount.compareTo(tranAmountDb) == 0 && "SUCCESS".equalsIgnoreCase(resultStatus)
				&& !utrNumber.trim().isEmpty()) {
			mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Successful.toString(),
					SubStatus.SALE_REQUEST_PROCESSED.getSubStatusValue(), transactionStatus,
					"Response received from Bank", utrNumber);

			transactionWebhookSender.sendWebhook(transactions, transactionStatus);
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
