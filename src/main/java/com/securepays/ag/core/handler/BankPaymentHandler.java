package com.securepays.ag.core.handler;

import com.securepays.ag.pgcommons.persistence.entity.Payment_Gateway;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Status;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;

public interface BankPaymentHandler {
	String processPayments(Transaction_Request txnRequest, Transactions transactions,
			Transaction_Status transactionStatus, Payment_Gateway paymentGateway);

}
