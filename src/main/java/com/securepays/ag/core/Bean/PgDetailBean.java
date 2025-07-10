package com.securepays.ag.core.Bean;

import java.io.Serializable;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Represents payment gateway (PG) detail information for a transaction.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class PgDetailBean implements Serializable {

	private static final long serialVersionUID = 1L;

	/**
	 * Type of checkout: - PG_CHECKOUT = 1 - MERCHANT_CHECKOUT = 2 -
	 * PG_CHECKOUT_WITH_PAYMODE = 3
	 */
	private String type;

	private String message;
	private String bankName;
	private String bankCode;

	/**
	 * Payment mode, e.g., CC (Credit Card), DC (Debit Card), UP (UPI), NB (Net
	 * Banking), WA (Wallet)
	 */
	private String paymode;

	private String cardNumber;
	private String cvv;
	private String expiryMonth;
	private String expiryYear;
	private String cardHolderName;
	private String mobileNumber;

	/**
	 * UPI payment method: e.g., collect, intent, qr
	 */
	private String upiPaymode;

	private String upiId;
}
