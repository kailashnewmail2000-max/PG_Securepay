package com.securepays.ag.core.BankUtils;

import org.springframework.stereotype.Component;

import com.securepays.ag.core.TxnUtils.GenericPaymentResponseWithPayment;
import com.securepays.ag.core.TxnUtils.GenericPaymentResponseWithPayment.PayMode;
import com.securepays.ag.pgcommons.persistence.entity.Payment_Gateway;
import com.securepays.ag.pgcommons.persistence.entity.Transaction_Request;
import com.securepays.ag.pgcommons.persistence.entity.Transactions;

/**
 * @author Avinash Kushwaha
 */
@Component
public class TestBankController {

	public String processPayments(Transaction_Request txnRequest, Transactions transactions,
			Payment_Gateway paymentGateway) {

		try {

			String internUrl = "upi://pay?pa=someone@upi&pn=Test%20Merchant&mc=1234&tid=TXN123456&tr="
					+ txnRequest.getAg_ref() + "&tn=Test%20payment&am=" + txnRequest.getAmount() + "&cu=INR";

			var response = GenericPaymentResponseWithPayment.buildPaymentResponse(PayMode.INTENT,
					txnRequest.getOrder_no(), null, null, txnRequest.getAmount(), null, null, internUrl);

			return GenericPaymentResponseWithPayment.toJson(response);

		} catch (Exception e) {
			// TODO: handle exception
		}
		var res = GenericPaymentResponseWithPayment.errorResponse("Samthing Waint Wrong ", txnRequest);

		return GenericPaymentResponseWithPayment.toJson(res);

	}

}
