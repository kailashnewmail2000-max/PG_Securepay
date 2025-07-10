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
public class CustomerDetails implements Serializable {
    private static final long serialVersionUID = 1L;

    private String customerFirstName;
    private String customerLastName;
    private String mobileNumber;
    private String emailId;

}