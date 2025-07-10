package com.securepays.ag.core.Bean;

import java.io.Serializable;
import java.math.BigDecimal;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class TxnResponse implements Serializable {
	private static final long serialVersionUID = 1L;

	private String transactionReference;
	private String bankReference;
	private BigDecimal transactionAmount;
	private BigDecimal refundedAmount;
	private String countryCode;
	private String currencyCode;
	private String transactionDateTime;
	private String refundReference;
	private String transactionStatus;
	private String responseCode;
	private String responseMessage;
	private String bankResponseMessage;
	private String refundDateTime;
	private String refundFailureReason;
	private String utrNumber; 
	private String refundReferenceNumber;

}
