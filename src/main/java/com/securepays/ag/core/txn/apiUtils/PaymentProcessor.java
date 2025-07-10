package com.securepays.ag.core.txn.apiUtils;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;

public class PaymentProcessor {

	public enum PaymentMode {
		CC, DC, UP, NB, WA
	}

	private static String baseUrl = "";

	public Map<String, String> processTransaction(Transaction_Request request) {
		Map<String, String> response = new ConcurrentHashMap<>();
		try {
			response.put("orderNumber", request.getOrder_no());
			response.put("amount", String.valueOf(request.getAmount()));
			response.put("txnDate", LocalDateTime.now().toString());
			response.put("transactionReference", request.getAg_ref());
			response.put("paymentMode", request.getPaymode_id());
			response.put("paymentUrl", "");
			response.put("status", "SUCCESS");
		} catch (Exception e) {
			response.put("status", "FAILED");
			response.put("error", e.getMessage());
		}
		return response;
	}

}
