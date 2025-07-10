package com.securepays.ag.core.Bean;

import java.io.Serializable;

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
public class BillingDetails implements Serializable {
	private static final long serialVersionUID = 1L;

	private String billAddress;
	private String billCity;
	private String billState;
	private String billCountry;
	private String billZip;

}