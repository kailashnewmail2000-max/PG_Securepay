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
public class MetaInfoBean implements Serializable {

	private static final long serialVersionUID = 1L;

	private String udf_1;
	private String udf_2;
	private String udf_3;
	private String udf_4;
	private String udf_5;
	private String udf_6;
	private String udf_7;

}
