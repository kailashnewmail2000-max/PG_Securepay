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
public class CardBean {

	private String cardNumber;
	private String cvv;
	private String expiryMonth;
	private String expiryYear;
	private String cardHolderName;

}
