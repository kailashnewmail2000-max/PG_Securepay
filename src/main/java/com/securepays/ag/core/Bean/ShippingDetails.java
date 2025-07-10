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
public class ShippingDetails implements Serializable {
    private static final long serialVersionUID = 1L;

    private String shippingAddress;
    private String shippingCity;
    private String shippingState;
    private String shippingCountry;
    private String shippingZip;
    private Integer shippingDays;
    private Integer addressCount;

}