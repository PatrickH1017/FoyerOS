package com.foyeros.web;

import java.io.Serializable;

/**
 * What a manager typed into a resident form. It is sent back to the page after a rejected save so the
 * fields are not lost. (Serializable because it is held in the session for that one redirect.)
 */
public record ResidentForm(String fullName, String email, String phone, String noticeChoice)
        implements Serializable {
}
