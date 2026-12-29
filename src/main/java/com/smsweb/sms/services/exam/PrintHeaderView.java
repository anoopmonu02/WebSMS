package com.smsweb.sms.services.exam;

/** A header ready to print: every value already resolved, empty strings for "nothing to print". */
public record PrintHeaderView(String name, String subLine, String address, String phone, String email,
                              String website, boolean hasLogo) {
}
