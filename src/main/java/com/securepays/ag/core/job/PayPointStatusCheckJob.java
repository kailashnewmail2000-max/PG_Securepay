package com.securepays.ag.core.job;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

import org.json.JSONObject;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskExecutor;
import org.springframework.http.HttpMethod;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.config.HighThroughputHttpClient;
import com.securepays.ag.core.config.HighThroughputHttpClient.Response;
import com.securepays.ag.core.webhookConfig.TransactionWebhookSender;
import com.securepays.ag.pgcommons.enums.SubStatus;
import com.securepays.ag.pgcommons.enums.TransactionStatus;
import com.securepays.ag.pgcommons.persistence.entity.Merchant_Pg_Mcc;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;

@Component
public class PayPointStatusCheckJob {

	private static final Logger log = LoggerFactory.getLogger(PayPointStatusCheckJob.class);

	private static final String statusUrl = "https://walletupi.paypointz.com/upi/getAllTransactionStatus?refId=";

	private static final String PG_ID = "683d748d74dd671196f823cb";

	private final MongoDbUtils mongoDbUtils;
	private final TransactionWebhookSender transactionWebhookSender;
	private final TaskExecutor taskExecutor;

	@Autowired
	public PayPointStatusCheckJob(MongoDbUtils mongoDbUtils, TransactionWebhookSender transactionWebhookSender,
			@Qualifier("taskExecutor") TaskExecutor taskExecutor) {
		this.mongoDbUtils = mongoDbUtils;
		this.transactionWebhookSender = transactionWebhookSender;
		this.taskExecutor = taskExecutor;
	}

	//@Scheduled(fixedRate = 5000)
	public void checkPayPointStatus() {
		log.info("✅ Scheduled job started: checkPayPointStatus");

		try {
			final List<Transaction_Status> pendingTxns = mongoDbUtils.getPendingTransaction(PG_ID);

			if (pendingTxns == null || pendingTxns.isEmpty()) {
				log.info("ℹ️ No pending transactions found for PG_ID '{}'.", PG_ID);
				return;
			}
			Transactions transaction = mongoDbUtils.getTransactionsBypgId(PG_ID);
			log.info("📦 Found {} pending transactions to process.", pendingTxns.size());

			final Merchant_Pg_Mcc merchantPgMcc = mongoDbUtils.getMerchantPgMcc(transaction);
			if (merchantPgMcc == null) {
				log.warn("⚠️ Merchant_Pg_Mcc not found. Aborting processing.");
				return;
			}

			for (Transaction_Status txn : pendingTxns) {
				processTransactionAsync(txn, merchantPgMcc);
			}
		} catch (Exception e) {
			log.error("❌ Error during status check job: {}", e.getMessage(), e);
		}
	}

	private void processTransactionAsync(Transaction_Status txn, Merchant_Pg_Mcc merchantPgMcc) {
		taskExecutor.execute(() -> {
			try {
				processTransaction(txn, merchantPgMcc);
			} catch (Exception e) {
				log.error("❌ Error processing txnId {}: {}", txn.getAg_ref(), e.getMessage(), e);
			}
		});
	}

	private void processTransaction(Transaction_Status txn, Merchant_Pg_Mcc merchantPgMcc) {
		if (txn == null || merchantPgMcc == null) {
			log.warn("⚠️ Skipping null transaction or merchant info.");
			return;
		}
		log.info("🔄 Processing transaction ID: {}", txn.getAg_ref());

		Map<String, String> headers = Map.of(

				"AuthKey", merchantPgMcc.getApi_key(), "InterfaceKey", merchantPgMcc.getEncryption_key(), "MerchantId",
				merchantPgMcc.getMcc());

		log.info("PaypointBankController Header  ::: " + headers.toString());
		String postingUrl = statusUrl + txn.getAg_ref();
		JSONObject payload = new JSONObject();
		Callable<Response> response = HighThroughputHttpClient.createTask(postingUrl, HttpMethod.POST,
				payload.toString(), headers);

		JSONObject json = null;
		String responseBody;
		Transaction_Request txnRequest = null;

		String resultCodeQr = null, resultStatusQr = null;

		try {
			Response httpResponse = response.call();
			responseBody = httpResponse.body();
			txnRequest = mongoDbUtils.getTransactionRequest(txn.getAg_ref());
			Transactions transactions = mongoDbUtils.fetchTransactions(txn.getAg_ref());

			log.info("PaypointBankController Response   ::: " + responseBody);

			mongoDbUtils.insertTransactionResponse(transactions, responseBody, "SC");

			json = new JSONObject(responseBody);
			resultCodeQr = getString(json, "resultCode");
			resultStatusQr = getString(json, "resultStatus");

			if ("000".equalsIgnoreCase(resultCodeQr) && "Success".equalsIgnoreCase(resultStatusQr)) {
				JSONObject data = json.getJSONObject("data");

				String pgRef = getString(data, "TransactionId");
				String agRef = getString(data, "ReferenceId");
				String utrNumber = getString(data, "CustomerRefNo");
				BigDecimal amount = getBigDeciaml(data, "Amount");

				mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Pending.toString(),
						SubStatus.VERIFICATION_RESPONSE_RECEIVED_FROM_PG_BANK.getSubStatusValue(), txn);

				BigDecimal tranAmountDb = transactions.getAmount().add(transactions.getSurcharge());

				if (amount.compareTo(tranAmountDb) == 0) {

					mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Successful.toString(),
							SubStatus.SALE_REQUEST_PROCESSED.getSubStatusValue(), txn, "Response Recived from Bank",
							utrNumber);

					transactionWebhookSender.sendWebhook(transactions, txn);

				}

				else {
					log.info("payPointUPIResponse:::payPointUPIResponse:::agref::" + agRef + "::Amount mismatch");

					mongoDbUtils.updateTransactionStatus(pgRef, txnRequest, TransactionStatus.Failed.toString(),
							SubStatus.AMOUNT_MISMATCH.getSubStatusValue(), txn, "Response Recived from Bank",
							utrNumber);
				}

			} else {
				log.info("payPointUPIResponse:::payPointUPIResponse:::agref::" + "  " + "Transaction not Found ");
			}

		} catch (Exception e) {
		}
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
	 * @param jsonObject
	 * @param key
	 * @return
	 */
	private static BigDecimal getBigDeciaml(JSONObject jsonObject, String key) {
		if (jsonObject != null && jsonObject.has(key)) {
			return jsonObject.optBigDecimal(key, null);
		}
		return null;
	}

}
