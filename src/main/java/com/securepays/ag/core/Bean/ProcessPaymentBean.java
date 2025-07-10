package com.securepays.ag.core.Bean;

import java.io.Serial;
import java.io.Serializable;
import java.math.BigDecimal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@ToString
@Builder
public class ProcessPaymentBean implements Serializable {

	@Serial
	private static final long serialVersionUID = 1L;

	// Payment gateway information
	private Integer pgCode;
	private String pgName;
	private String pgId;

	// Transaction details
	private String transactionRefNumber;
	private String orderNumber;
	private BigDecimal amount;
	private BigDecimal surcharge;
	private String payMode;

	// Card details
	private String cardNumber;
	private String cvv;
	private String expiryMonth;
	private String expiryYear;
	private String cardHolderName;
	private String cardType;

	// Customer and merchant identifiers
	private String mobileNumber;
	private String meId; // Merchant  ID
	private String meCode; // Merchant Code
}
