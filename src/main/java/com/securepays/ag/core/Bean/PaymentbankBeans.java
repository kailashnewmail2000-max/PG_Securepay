package com.securepays.ag.core.Bean;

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
public class PaymentbankBeans {

	private String pgId;
	private Integer pgCode;
	private String paymodeId;
	private String pgName;

}
