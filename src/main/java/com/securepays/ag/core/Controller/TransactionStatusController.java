package com.securepays.ag.core.Controller;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import javax.servlet.http.HttpServletRequest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.securepays.ag.core.Bean.CustomerDetails;
import com.securepays.ag.core.Bean.OtherDetails;
import com.securepays.ag.core.Bean.TransactionStatusResponseBean;
import com.securepays.ag.core.Bean.TxnResponse;
import com.securepays.ag.core.TxnUtils.CommonsUtils;
import com.securepays.ag.core.TxnUtils.Validations;
import com.securepays.ag.daoservice.DaoServiceInternal;
import com.securepays.ag.pgcommons.enums.RequestStatus;
import com.securepays.ag.pgcommons.persistence.entity.Refund;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Users;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilter;
import com.securepays.ag.pgcommons.spi.persistence.DAOFilterType;
import com.securepays.ag.pgcommons.spi.persistence.KVR;
@CrossOrigin(origins = "*")

@RestController
@RequestMapping("/api/v1/payments")
public class TransactionStatusController {

	private static final Logger logger = LoggerFactory.getLogger(TransactionStatusController.class);
	private final DaoServiceInternal daoServiceInternal;
	private final Validations validations;

	public TransactionStatusController(DaoServiceInternal daoServiceInternal, Validations validations) {
		this.daoServiceInternal = daoServiceInternal;
		this.validations = validations;
	}

	protected String getShortIdentifier() {
		return logger.getName();
	}

	public record StstusRequestBean(String orderNumber, String getWayRefNymber, String bankRefNumber) {
	}

	@Async("taskExecutor")
	@PostMapping("/status")
	public CompletableFuture<ResponseEntity<?>> checkStatus(@RequestBody StstusRequestBean statusRequest,
			HttpServletRequest request, @RequestHeader(value = "Authorization", required = false) String authorization,
			@RequestHeader(value = "X-IP", required = false) String ip) throws ClassNotFoundException {
		try {
			String requesterIp = CommonsUtils.getRequestIp(request);
			String userAgent = CommonsUtils.getRequestUserAgent(request);
			logger.info("Client IP Address: " + (requesterIp != null ? requesterIp : "Unknown"));
			logger.info("User-Agent: " + (userAgent != null ? userAgent : "Unknown"));

		} catch (Exception e) {

		}
		List<String> missingHeaders = Validations.validateHeadersForStatus(authorization, ip);

		if (!missingHeaders.isEmpty()) {
			return CompletableFuture.completedFuture(ResponseEntity.badRequest().body(Map.of("status", "error",
					"message", "Missing or empty headers: " + String.join(", ", missingHeaders))));
		}

		if ((statusRequest.orderNumber() == null || statusRequest.orderNumber().trim().isEmpty())
				&& (statusRequest.getWayRefNymber() == null || statusRequest.getWayRefNymber().trim().isEmpty())
				&& (statusRequest.bankRefNumber() == null || statusRequest.bankRefNumber().trim().isEmpty())) {
			return CompletableFuture
					.completedFuture(ResponseEntity.badRequest().body(Map.of("status", "error", "message",
							"At least one of 'orderNumber', 'getWayRefNymber', or 'bankRefNumber' must be provided")));

		}

		Users users = validations.checkUsersByToken(authorization);

		if (users == null) {
			return CompletableFuture.completedFuture(ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(
					Map.of("status", "error", "message", "Unauthorized: Invalid or missing user details for token")));

		}
		try {
			DAOFilter tsFilter = new DAOFilter(DAOFilterType.OR);
			if (statusRequest.orderNumber() == null || statusRequest.orderNumber().trim().isEmpty()) {
				tsFilter.addKVR(KVR.eq(Transaction_Status.Fields.order_no, statusRequest.orderNumber()));
			} else if (statusRequest.getWayRefNymber() == null || statusRequest.getWayRefNymber().trim().isEmpty()) {
				tsFilter.addKVR(KVR.eq(Transaction_Status.Fields.ag_ref, statusRequest.getWayRefNymber()));
			} else if (statusRequest.bankRefNumber() == null || statusRequest.bankRefNumber().trim().isEmpty()) {
				tsFilter.addKVR(KVR.eq(Transaction_Status.Fields.pg_ref, statusRequest.bankRefNumber()));
			}
			tsFilter.addKVR(KVR.eq(Transaction_Status.Fields.me_id, users.getMe_id()));

			Transaction_Status transactionStatus = daoServiceInternal.findOne(Transaction_Status.class.getSimpleName(),
					tsFilter);

			if (transactionStatus == null) {
				return CompletableFuture.completedFuture(ResponseEntity.badRequest()
						.body(Map.of("status", "error", "message", "Transaction not found !!")));
			}
			DAOFilter trFilter = new DAOFilter(DAOFilterType.AND);
			trFilter.addKVR(KVR.eq(Transaction_Request.Fields.ag_ref, transactionStatus.getAg_ref()));

			Transaction_Request transactionRequest = daoServiceInternal
					.findOne(Transaction_Request.class.getSimpleName(), trFilter);

			if (transactionRequest == null) {
				return CompletableFuture.completedFuture(ResponseEntity.badRequest()
						.body(Map.of("status", "error", "message", "Transaction not found !!")));
			}

			final TransactionStatusResponseBean txnResponse = new TransactionStatusResponseBean();

			txnResponse.setOrderNumber(transactionRequest.getOrder_no());

			TxnResponse txnResponsedb = new TxnResponse();

			txnResponsedb.setBankReference(transactionStatus.getPg_ref());
			txnResponsedb.setTransactionAmount(transactionRequest.getAmount());
			txnResponsedb.setTransactionReference(transactionRequest.getAg_ref());
			txnResponsedb.setCountryCode(transactionRequest.getCountry_code());
			txnResponsedb.setCurrencyCode(transactionRequest.getCurrency_code());
			txnResponsedb.setTransactionDateTime(transactionRequest.getCreation_date_str());
			txnResponsedb.setTransactionStatus(transactionStatus.getStatus());
			txnResponsedb.setResponseCode(RequestStatus.Successful.getRequestStatus());
			txnResponsedb.setResponseMessage(RequestStatus.Successful.toString());
			txnResponsedb.setUtrNumber(transactionStatus.getCust_ref());

			String substatus = transactionStatus.getSub_status();

			if (substatus != null && !substatus.trim().isEmpty() && (substatus.equalsIgnoreCase("04")
					|| substatus.equalsIgnoreCase("18") || substatus.equalsIgnoreCase("19"))) {
				DAOFilter rFilter = new DAOFilter(DAOFilterType.AND);
				rFilter.addKVR(KVR.eq(Refund.Fields.ag_ref, rFilter));
				Refund refund = daoServiceInternal.findOne(Refund.class.getSimpleName(), rFilter);
				txnResponsedb.setRefundedAmount(refund.getRefund_amount());
				txnResponsedb.setRefundDateTime(refund.getCreation_date_str());
				txnResponsedb.setRefundReference(refund.getRefund_ref());
				txnResponsedb.setRefundReferenceNumber(refund.getRrn());
				txnResponsedb.setRefundFailureReason(refund.getRefund_failure_reason());

			}

			txnResponse.setTxnResponse(txnResponsedb);

			CustomerDetails customerDetails = new CustomerDetails();
			customerDetails.setCustomerFirstName(transactionRequest.getCust_name());
			customerDetails.setCustomerLastName(transactionRequest.getCust_name());
			customerDetails.setEmailId(transactionRequest.getEmail_id());
			customerDetails.setMobileNumber(transactionRequest.getMobile_no());

			txnResponse.setCustomerDetails(customerDetails);

			OtherDetails otherDetails = new OtherDetails();

			otherDetails.setUdf_1(transactionRequest.getUdf_1());
			otherDetails.setUdf_2(transactionRequest.getUdf_2());
			otherDetails.setUdf_3(transactionRequest.getUdf_3());
			otherDetails.setUdf_4(transactionRequest.getUdf_4());
			otherDetails.setUdf_5(transactionRequest.getUdf_5());

			txnResponse.setOtherDetails(otherDetails);

			Map<String, Object> payload = Map.of("status", "success", "message", "Status fetched successfully", "data",
					Map.of("transaction", txnResponse));
			return CompletableFuture.completedFuture(ResponseEntity.ok().body(payload));

		} catch (Exception e) {
			// TODO: handle exception
		}
		return CompletableFuture.completedFuture(
				ResponseEntity.badRequest().body(Map.of("status", "error", "message", "Something went wrong")));
	}
}
