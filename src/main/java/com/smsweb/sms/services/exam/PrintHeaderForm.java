package com.smsweb.sms.services.exam;

import lombok.Getter;
import lombok.Setter;

/** The School Profile fields as typed on App Config > School Profile. */
@Getter
@Setter
public class PrintHeaderForm {
    private String institutionName;
    private String institutionNameLocal;
    private String subLine;
    private String subLineLocal;
    private String address;
    private String addressLocal;
    private String phone;
    private String email;
    private String website;
    private String reportLanguage = "EN";
    private boolean removeLogo;
    private boolean removeStamp;
}
