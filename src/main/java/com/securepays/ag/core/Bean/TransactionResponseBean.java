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
public class TransactionResponseBean implements Serializable {

	private static final long serialVersionUID = 1L;
	
	private String orderNumber;
	private BigDecimal amount;
	private String countryCode;
	private String currencyCode;
	private String paymode; 
	private String transactionReference;
	private String bankReference;
	private String transactionDateTime;
	private String transactionStatus;
	private String responseCode;
	private String responseMessage;
	private String utrNumber;
    private String customerName;
    private String mobileNumber;
    private String emailId;
  

	
}
