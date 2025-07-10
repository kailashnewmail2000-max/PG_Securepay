package com.securepays.ag.core.bankCallBack;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.webhookConfig.TransactionWebhookSender;
import com.securepays.ag.pgcommons.enums.SubStatus;
import com.securepays.ag.pgcommons.enums.TransactionStatus;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;
import com.securepays.ag.pgcommons.utils.JsonUtils;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

@Controller
@RequestMapping("/transactions/v1")
public class PayPointCallBackResponse {

	private static final Logger LOGGER = LoggerFactory.getLogger(PayPointCallBackResponse.class);

	protected String getShortIdentifier() {
		return LOGGER.getName();
	}

	public final MongoDbUtils mongoDbUtils;

	public PayPointCallBackResponse(MongoDbUtils mongoDbUtils) {
		this.mongoDbUtils = mongoDbUtils;
	}

	@Autowired
	private TransactionWebhookSender transactionWebhookSender;

	@RequestMapping(value = "/payPointUPIResponse", method = { RequestMethod.GET,
			RequestMethod.POST }, headers = "Accept=application/json")
	public ResponseEntity<String> callBackResponse(HttpServletRequest request, HttpServletResponse response,
			HttpSession session, final RedirectAttributes redirectAttributes) {

		LOGGER.info("payPointUPIResponse:::payPointUPIResponse:::START");
		
		try {
			String ip = CommonsUtils.getRequestIp(request);
			String userAgent = CommonsUtils.getRequestUserAgent(request);
			LOGGER.info("Client IP Address: " + (ip != null ? ip : "Unknown"));
			LOGGER.info("User-Agent: " + (userAgent != null ? userAgent : "Unknown"));

		} catch (Exception e) {
			
		}

		BufferedReader in = null;
		StringBuilder callBackResponse = new StringBuilder();
		JsonObject res = new JsonObject();
		try {

			in = new BufferedReader(new InputStreamReader(request.getInputStream()));
			String inputLine;

			while ((inputLine = in.readLine()) != null) {
				callBackResponse.append(inputLine);
			}

		} catch (Exception e) {
			e.printStackTrace();
		} finally {
			if (null != in) {
				try {
					in.close();
				} catch (IOException e) {
				}
			}
		}

		if (null == callBackResponse || callBackResponse.length() == 0) {
			res.addProperty("status", "FAIL");
			LOGGER.info("payPointUPIResponse::::::Yas bank CALLBACK RESPONSE:::" + res.toString());
			return new ResponseEntity<String>(res.toString(), HttpStatus.OK);
		}
		try {

			LOGGER.info("payPointUPIResponse::::::PayPoint bank CALLBACK RESPONSE:::" + callBackResponse.toString());

			JsonObject rootObject = JsonParser.parseString(callBackResponse.toString()).getAsJsonObject();

			JsonObject data = JsonUtils.getJsonObject(rootObject, "data");

			String txnRef = JsonUtils.getString(data, "refId");
			Transaction_Request txnRequest = mongoDbUtils.getTransactionRequest(txnRef);

			if (txnRequest != null) {
				Transactions transactions = mongoDbUtils.fetchTransactions(txnRef);

				mongoDbUtils.insertTransactionResponse(transactions, callBackResponse.toString(), "CB");

				String pgRef = JsonUtils.getString(data, "id");
				String utrNumber = JsonUtils.getString(data, "rrn");
				String amount = JsonUtils.getString(data, "amount");

				String resultCode = JsonUtils.getString(rootObject, "resultCode");
				String resultStatus = JsonUtils.getString(rootObject, "resultStatus");

				Transaction_Status transactionStatus = mongoDbUtils.getTransactionStatus(txnRequest.getMe_id(), txnRef);

				if (!(transactionStatus.getSub_status().equals("05") || transactionStatus.getSub_status().equals("06")
						|| transactionStatus.getSub_status().equals("07")
						|| transactionStatus.getSub_status().equals("08"))) {

					res.addProperty("status", "SUCCESS");
					return new ResponseEntity<String>(res.toString(), HttpStatus.OK);
				}

				mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Pending.toString(),
						SubStatus.VERIFICATION_RESPONSE_RECEIVED_FROM_PG_BANK.getSubStatusValue(), transactionStatus);

				BigDecimal transAmount = new BigDecimal(amount);

				BigDecimal tranAmountDb = transactions.getAmount().add(transactions.getSurcharge());

				if (transAmount.compareTo(tranAmountDb) == 0) {
					if ("000".equalsIgnoreCase(resultCode) && "success".equalsIgnoreCase(resultStatus)) {

						mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Successful.toString(),
								SubStatus.SALE_REQUEST_PROCESSED.getSubStatusValue(), transactionStatus,
								"Response Recived from Bank", utrNumber);

						transactionWebhookSender.sendWebhook(transactions, transactionStatus);

					}

				}

				else {
					LOGGER.info("payPointUPIResponse:::payPointUPIResponse:::agref::" + txnRef + "::Amount mismatch");

					mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Failed.toString(),
							SubStatus.AMOUNT_MISMATCH.getSubStatusValue(), transactionStatus,
							"Response Recived from Bank", utrNumber);
				}

			} else {
				LOGGER.info("payPointUPIResponse:::payPointUPIResponse:::agref::" + txnRef + "Transaction not Found ");
			}

		} catch (Exception e) {
			// TODO: handle exception
		}
		res.addProperty("status", "SUCCESS");
		return new ResponseEntity<String>(res.toString(), HttpStatus.OK);

	}

}
