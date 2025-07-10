package com.securepays.ag.core.Bean;

import java.io.Serializable;
import java.math.BigDecimal;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * @author Avinash Kushwaha
 */

@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class TransactionRequestBean implements Serializable {

	private static final long serialVersionUID = 1L;
	private String orderNumber;
	private BigDecimal amount;
	private String countryCode;
	private String currencyCode;
	private String responseUrl;
	private String webhookUrl;
	private MetaInfoBean metaInfo;
	private PgDetailBean paymentInfo;
	private ItemDetails itemDetails;
	private ShippingDetails shippingDetails;
	private BillingDetails billingDetails;
	private CustomerDetails customerDetails;
	
}
