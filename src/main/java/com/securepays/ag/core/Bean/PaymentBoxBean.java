package com.securepays.ag.core.Bean;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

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
public class PaymentBoxBean implements Serializable {

	private static final long serialVersionUID = 1L;
	private String agId;
	private String agCode;
	private String meCode;
	private String meId;
	private String orderNumber;
	private String transactionRefNumber;
	private String key;
	private BigDecimal amount;
	private BigDecimal surcharge;
	private PaymentPageConfiBean paymentPageConfi;
	private Map<String, List<PaymentbankBeans>> bankList;

}
