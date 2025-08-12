package com.securepays.ag.core.BankUtils;

import java.io.IOException;
import java.net.URLDecoder;
import java.util.Map;
import java.util.Optional;

import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.core.TxnUtils.GenericPaymentResponseWithPayment;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.TxnUtils.GenericPaymentResponseWithPayment.PayMode;
import com.securepays.ag.core.config.HighThroughputHttpClient;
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
public class EvokQrPaymentController implements BankPaymentHandler {

	private static final Logger logger = LoggerFactory.getLogger(EvokQrPaymentController.class);

	public final MongoDbUtils mongoDbUtils;

	public EvokQrPaymentController(MongoDbUtils mongoDbUtils) {
		this.mongoDbUtils = mongoDbUtils;

	}

	@Override
	public String processPayments(Transaction_Request txnRequest, Transactions transactions,
			Transaction_Status transactionStatus, Payment_Gateway paymentGateway) {

		try {

			Merchant_Pg_Mcc merchantPgMcc = mongoDbUtils.getMerchantPgMcc(transactions);

			if (merchantPgMcc == null) {
				var response = GenericPaymentResponseWithPayment.errorResponse("Merchant MCC configuration not found",
						txnRequest);

				return GenericPaymentResponseWithPayment.toJson(response);
			}

			Map<String, String> headers = Map.of("cid", merchantPgMcc.getApi_key());

			logger.info("EvokQrPaymentController Header  ::: " + headers.toString());
			String postingUrl = paymentGateway.getPosting_url() + "/evok/qr/v1/dqr";

			String plainRequest = generateQrRequest(txnRequest, transactions, merchantPgMcc);

			logger.info("EvokQrPaymentController Request  ::: " + plainRequest);

			mongoDbUtils.insertTransactionResponse(transactions, plainRequest, "I");

			Map<String, String> mapEncValue = CommonsUtils.parseKeyValuePairs(merchantPgMcc.getEncryption_key(), "|",
					"=");

			String ENC_KEY = mapEncValue.getOrDefault("ENC_KEY", "");

			if (ENC_KEY.isEmpty()) {
				throw new IllegalArgumentException("Missing required parameters for generating QR request.");
			}

			String encryptRequest = CommonsUtils.encrypt(plainRequest, ENC_KEY);

			String response = HighThroughputHttpClient.sendPostRequest(postingUrl, headers, encryptRequest);

			String decryptResponse = CommonsUtils.decryptResponse(response, ENC_KEY);

			mongoDbUtils.insertTransactionResponse(transactions, decryptResponse, "T");

			try {

				Map<String, String> responseMap = CommonsUtils.parseJson(decryptResponse);

				String intentUrl = Optional.ofNullable(responseMap.get("qrString")).orElse(null);

				if (intentUrl == null) {

					var respoisne = GenericPaymentResponseWithPayment.errorResponse(
							"Payment failed due to a temporary issue with the bank's systems. Please try again later.",
							txnRequest);
					mongoDbUtils.updateTransactionStatus("", txnRequest, TransactionStatus.Failed.toString(),
							SubStatus.SALE_REQUEST_FAILED.getSubStatusValue(), transactionStatus);

					return GenericPaymentResponseWithPayment.toJson(respoisne);
				}

				String decodedIntentUrl = URLDecoder.decode(intentUrl, "UTF-8");

				var respionse1 = GenericPaymentResponseWithPayment.buildPaymentResponse(PayMode.INTENT,
						txnRequest.getOrder_no(), null, txnRequest.getAg_ref(), txnRequest.getAmount(), null, null,
						decodedIntentUrl);

				return GenericPaymentResponseWithPayment.toJson(respionse1);

			} catch (Exception e) {
				// TODO: handle exception
				var respoisne = GenericPaymentResponseWithPayment.errorResponse(
						"Payment failed due to a temporary issue with the bank's systems. Please try again later.",
						txnRequest);

				mongoDbUtils.updateTransactionStatus("", txnRequest, TransactionStatus.Failed.toString(),
						SubStatus.SALE_REQUEST_FAILED.getSubStatusValue(), transactionStatus);

				return GenericPaymentResponseWithPayment.toJson(respoisne);
			}

		} catch (Exception e) {
			// TODO: handle exception
			e.printStackTrace();
			var respoisne = GenericPaymentResponseWithPayment.errorResponse("Internal server error occurred",
					txnRequest);
			return GenericPaymentResponseWithPayment.toJson(respoisne);
		}

	}

	/**
	 * @param txnRequest
	 * @param transactions
	 * @param merchantPgMcc
	 * @return
	 * @throws IOException
	 */
	private static String generateQrRequest(Transaction_Request txnRequest, Transactions transactions,
			Merchant_Pg_Mcc merchantPgMcc) throws IOException {

		Map<String, String> mapValue = CommonsUtils.parseKeyValuePairs(merchantPgMcc.getMcc(), "|", "=");
		Map<String, String> mapEncValue = CommonsUtils.parseKeyValuePairs(merchantPgMcc.getEncryption_key(), "|", "=");

		String source = mapValue.getOrDefault("MID", "");
		String terminalId = mapValue.getOrDefault("SID", "");
		String CHECKSUM_KEY = mapEncValue.getOrDefault("CHECKSUM_KEY", "");

		if (source.isEmpty() || terminalId.isEmpty() || CHECKSUM_KEY.isEmpty()) {
			throw new IllegalArgumentException("Missing required parameters for generating QR request.");
		}

		String extTransactionId = txnRequest.getAg_ref();
		String channel = "api";
		String amount = CommonsUtils.getTotalAmount(transactions);
		String minAmount = "";
		String remark = "payment";
		String sid = terminalId;
		String reciept = "";
		String type = "D";

		JSONObject obj = new JSONObject();
		obj.put("source", source);
		obj.put("channel", channel);
		obj.put("extTransactionId", extTransactionId);
		obj.put("amount", amount);
		obj.put("minAmount", minAmount);
		obj.put("terminalId", terminalId);
		obj.put("sid", sid);
		obj.put("reciept", reciept);
		obj.put("remark", remark);
		obj.put("type", type);
		String checksum = CommonsUtils.generateQRChecksum(obj, CHECKSUM_KEY);
		obj.put("checksum", checksum);

		return obj.toString();

	}

}
