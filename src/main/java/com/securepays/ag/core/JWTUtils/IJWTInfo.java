package com.securepays.ag.core.JWTUtils;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

@Getter
@Setter
@ToString(callSuper = true)
@NoArgsConstructor
@AllArgsConstructor
public class IJWTInfo {

    private String user_name; // TODO: change this to login_input
    //	private String password;
    private String token;
    private String user_id;

}
