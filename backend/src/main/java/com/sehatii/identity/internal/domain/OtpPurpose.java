package com.sehatii.identity.internal.domain;

/** What an OTP challenge is for ({@code otp_challenge_purpose_ck}, V003; CV-11; S5-03). */
public enum OtpPurpose {
    /** EP-006 and EP-007: the registration's phone (AC-01 on OT-02). */
    REGISTRATION,
    /** EP-017 and EP-018: a guest booking's phone (an OTP proof on OT-02). Slice 1, D4. */
    GUEST_BOOKING,
    /** EP-019 and EP-020: the manage gate of one appointment (a guest session on OT-02). Slice 1, D4. */
    GUEST_MANAGE
}
