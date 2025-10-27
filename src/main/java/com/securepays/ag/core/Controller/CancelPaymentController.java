package com.securepays.ag.core.Controller;

import java.util.Map;

import javax.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.securepays.ag.core.Bean.TransactionResponseBean;
import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.core.TxnUtils.MongoDbUtils;
import com.securepays.ag.core.TxnUtils.OtherAPIsUtils;
import com.securepays.ag.pgcommons.enums.SubStatus;
import com.securepays.ag.pgcommons.enums.TransactionStatus;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
@RestController
@CrossOrigin(origins = "*")

@RequestMapping("/api/v1/payments")
public class CancelPaymentController {

	private static final Logger logger = LoggerFactory.getLogger(CancelPaymentController.class);
	private final MongoDbUtils mongoDbUtils;
	private final OtherAPIsUtils otherAPIsUtils;

	public record PayloadWrapper(String meId, String txnRef, String message) {
	}

	public CancelPaymentController(MongoDbUtils mongoDbUtils, OtherAPIsUtils otherAPIsUtils) {
		this.mongoDbUtils = mongoDbUtils;
		this.otherAPIsUtils = otherAPIsUtils;

	}

	protected String getShortIdentifier() {
		return logger.getName();
	}

	@PostMapping("/cancel")
	public ResponseEntity<Object> cancelTransaction(@RequestBody PayloadWrapper cancelRequest,
			HttpServletRequest request) {
		try {
			String ip = CommonsUtils.getRequestIp(request);
			String userAgent = CommonsUtils.getRequestUserAgent(request);
			logger.info("Client IP Address: " + (ip != null ? ip : "Unknown"));
			logger.info("User-Agent: " + (userAgent != null ? userAgent : "Unknown"));

		} catch (Exception e) {

		}
		
		try {
			String meId = cancelRequest.meId;
			String agRef = cancelRequest.txnRef;
			String message = cancelRequest.message;

			if (meId == null || meId.isBlank() || agRef == null || agRef.isBlank()) {
				return ResponseEntity.badRequest()
						.body(Map.of("status", "error", "message", "meId and txnRef are required"));
			}

			Transaction_Status transactionStatus = mongoDbUtils.getTransactionStatus(meId, agRef);
			if (transactionStatus == null) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
						Map.of("status", "error", "message", "Transaction not found for the given me_id and ag_ref"));
			}

			Transaction_Request transactionRequest = mongoDbUtils.getTransactionRequest(agRef);
			if (transactionRequest == null) {
				return ResponseEntity.status(HttpStatus.NOT_FOUND).body(
						Map.of("status", "error", "message", "Transaction request not found for the given ag_ref"));
			}

			// Check if transaction is in "Pending" status with valid sub_status
			String status = transactionStatus.getStatus();
			String subStatus = transactionStatus.getSub_status();

			boolean isPending = "Pending".equalsIgnoreCase(status);
			boolean validSubStatus = "03".equals(subStatus) || "05".equals(subStatus);

			if (!(isPending && validSubStatus)) {
				return ResponseEntity.badRequest()
						.body(Map.of("status", "error", "message", "Transaction is not in a pending state"));
			}

			mongoDbUtils.updateTransactionStatus("", transactionRequest, TransactionStatus.Failed.toString(),
					SubStatus.CANCELLED_BY_CUSTOMER.getSubStatusValue(), transactionStatus, message);

			TransactionResponseBean response = otherAPIsUtils.commonConfigurationResponse(transactionRequest, "00032");

			return ResponseEntity.ok(Map.of("status", "success", "message",
					"Transaction has been cancelled by the customer", "data", Map.of("transaction", response)));
		} catch (Exception e) {
			e.printStackTrace();
			logger.error("Error cancelling transaction", e);
			return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
					.body(Map.of("status", "error", "message", "Internal server error"));
		}
	}

}
