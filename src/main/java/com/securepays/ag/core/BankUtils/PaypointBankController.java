package com.securepays.ag.core.BankUtils;

import java.math.BigDecimal;
import java.util.Map;
import java.util.concurrent.Callable;

import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;

import com.securepays.ag.core.Test.BoofCVQrDecoder;
import com.securepays.ag.core.TxnUtils.GenericPaymentResponseWithPayment;
import com.securepays.ag.core.TxnUtils.GenericPaymentResponseWithPayment.PayMode;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.config.HighThroughputHttpClient;
import com.securepays.ag.core.config.HighThroughputHttpClient.Response;
import com.securepays.ag.core.handler.BankPaymentHandler;
import com.securepays.ag.pgcommons.enums.SubStatus;
import com.securepays.ag.pgcommons.enums.TransactionStatus;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Pg_Mcc;
import com.securepays.ag.pgcommons.persistence.entity.Payment_Gateway;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;

/**
 * @author Avinash Kushwaha
 */
@Component
public class PaypointBankController implements BankPaymentHandler {

	public final MongoDbUtils mongoDbUtils;

	public PaypointBankController(MongoDbUtils mongoDbUtils) {
		this.mongoDbUtils = mongoDbUtils;

	}

	private static final Logger logger = LoggerFactory.getLogger(PaypointBankController.class);

	public String processPayments(Transaction_Request txnRequest, Transactions transactions,
			Transaction_Status transactionStatus, Payment_Gateway paymentGateway) {
		logger.info("PaypointBankController is called !!!!");
		try {

			Merchant_Pg_Mcc merchantPgMcc = mongoDbUtils.getMerchantPgMcc(transactions);

			if (merchantPgMcc == null) {
				var response = GenericPaymentResponseWithPayment.errorResponse("Merchant MCC configuration not found",
						txnRequest);

				return GenericPaymentResponseWithPayment.toJson(response);
			}

			String amount = getTotalAmount(transactions);

			Map<String, String> headers = Map.of(

					"AuthKey", merchantPgMcc.getApi_key(), "InterfaceKey", merchantPgMcc.getEncryption_key(),
					"MerchantId", merchantPgMcc.getMcc());

			logger.info("PaypointBankController Header  ::: " + headers.toString());
			String postingUrl = paymentGateway.getPosting_url() + "getOrderId";

			JSONObject payload = new JSONObject();

			payload.put("receipt", txnRequest.getAg_ref());
			payload.put("amount", amount);
			payload.put("name", txnRequest.getCust_name());
			payload.put("mobileNo", txnRequest.getMobile_no());
			payload.put("Remarks", "Process txn");
			payload.put("Latitude", "19.191970");
			payload.put("Longitude", "72.972060");
			payload.put("Location", "India");
			payload.put("IPAddress", "10.0.77.13");

			logger.info("PaypointBankController Request  ::: " + payload.toString());

			mongoDbUtils.insertTransactionResponse(transactions, payload.toString(), "I");

			Callable<Response> response = HighThroughputHttpClient.createTask(postingUrl, HttpMethod.POST,
					payload.toString(), headers);

			JSONObject json = null;
			String responseBody;
			try {
				Response httpResponse = response.call();

				responseBody = httpResponse.body();

				logger.info("PaypointBankController Response   ::: " + responseBody);

				mongoDbUtils.insertTransactionResponse(transactions, responseBody, "T");

				json = new JSONObject(responseBody);

			} catch (Exception e) {
				// TODO: handle exception
				var respoisne = GenericPaymentResponseWithPayment.errorResponse(
						"Payment failed due to a temporary issue with the bank's systems. Please try again later.",
						txnRequest);

				mongoDbUtils.updateTransactionStatus("", txnRequest, TransactionStatus.Failed.toString(),
						SubStatus.SALE_REQUEST_FAILED.getSubStatusValue(), transactionStatus);

				return GenericPaymentResponseWithPayment.toJson(respoisne);
			}

			String resultCode = getString(json, "resultCode");
			String resultStatus = getString(json, "resultStatus");
			String resultMessage = getString(json, "resultMessage");
			if ("000".equalsIgnoreCase(resultCode) && "Success".equalsIgnoreCase(resultStatus)
					&& "Success".equalsIgnoreCase(resultMessage)) {

				String qrUrl = paymentGateway.getPosting_url() + "generatedynamicqr";

				JSONObject payloadQr = new JSONObject();
				payloadQr.put("OrderId", txnRequest.getAg_ref());
				payloadQr.put("Remarks", "Process txn");
				payloadQr.put("CollectExpiryAfter", "5");
				payloadQr.put("Amount", amount);
				payloadQr.put("Latitude", "19.181970");
				payloadQr.put("Longitude", "72.872060");
				payloadQr.put("Location", "India");
				payloadQr.put("IPAddress", "10.0.77.13");
				payloadQr.put("DeviceSerial", "Chrome");
				payloadQr.put("DeviceOS", "Windows");
				payloadQr.put("AppTechName", "com.digikhata.in");

				mongoDbUtils.insertTransactionResponse(transactions, payloadQr.toString(), "QR");

				Callable<Response> qrResponse = HighThroughputHttpClient.createTask(qrUrl, HttpMethod.POST,
						payloadQr.toString(), headers);
				String resultCodeQr = null, resultStatusQr = null;
				JSONObject jsonQr = null;
				try {

					Response httpResponseQr = qrResponse.call();

					String responseBodyQr = httpResponseQr.body();

					logger.info("PaypointBankController responseBodyQr   ::: " + responseBodyQr);

					mongoDbUtils.insertTransactionResponse(transactions, responseBodyQr, "R");
					jsonQr = new JSONObject(responseBodyQr);

					resultCodeQr = getString(jsonQr, "resultCode");
					resultStatusQr = getString(jsonQr, "resultStatus");
				} catch (Exception e) {
					// TODO: handle exception
					var respoisne = GenericPaymentResponseWithPayment.errorResponse(
							"Payment failed due to a temporary issue with the bank's systems. Please try again later.",
							txnRequest);

					mongoDbUtils.updateTransactionStatus("", txnRequest, TransactionStatus.Failed.toString(),
							SubStatus.SALE_REQUEST_FAILED.getSubStatusValue(), transactionStatus);

					return GenericPaymentResponseWithPayment.toJson(respoisne);
				}

				if ("000".equalsIgnoreCase(resultCodeQr) && "Success".equalsIgnoreCase(resultStatusQr)) {

					JSONObject data = jsonQr.getJSONObject("data");

					String qrData = getString(data, "qrCodeImage");
					String cleanedBase64 = removeBase64Prefix(qrData);

					String intentUrl = BoofCVQrDecoder.decodeBase64Qr(cleanedBase64);

					var respionse1 = GenericPaymentResponseWithPayment.buildPaymentResponse(PayMode.INTENT,
							txnRequest.getOrder_no(), null, txnRequest.getAg_ref(), txnRequest.getAmount(), null, null,
							intentUrl);

					return GenericPaymentResponseWithPayment.toJson(respionse1);
				}

			} else {

				var respoisne = GenericPaymentResponseWithPayment.errorResponse("Get OrderId issue in Bank !!! ",
						txnRequest);

				return GenericPaymentResponseWithPayment.toJson(respoisne);
			}

		} catch (Exception e) {
			// TODO: handle exception
			e.printStackTrace();
			var respoisne = GenericPaymentResponseWithPayment.errorResponse("Internal server error occurred",
					txnRequest);
			return GenericPaymentResponseWithPayment.toJson(respoisne);
		}
		var respoisne = GenericPaymentResponseWithPayment.errorResponse("Somthin went Wrong", txnRequest);

		return GenericPaymentResponseWithPayment.toJson(respoisne);
	}

	/**
	 * @param jsonObject
	 * @param key
	 * @return
	 */
	private static String getString(JSONObject jsonObject, String key) {
		if (jsonObject != null && jsonObject.has(key)) {
			return jsonObject.optString(key, null);
		}
		return null;
	}

	/**
	 * @param base64String
	 * @return
	 */
	private static String removeBase64Prefix(String base64String) {
		String prefix = "data:image/png;base64,";
		if (base64String.startsWith(prefix)) {
			return base64String.substring(prefix.length());
		}
		return base64String;
	}

	private static String getTotalAmount(Transactions transactions) {
		if (transactions == null)
			return "0.00";

		BigDecimal amount = transactions.getAmount();
		BigDecimal surcharge = transactions.getSurcharge();

		if (amount == null || surcharge == null) {
			return "0.00";
		}

		BigDecimal total = amount.add(surcharge);
		return total.toPlainString();
	}

}
