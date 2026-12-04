package com.klu.attendance.shared.domain;

/**
 * Domain exception raised when arithmetic or comparison is attempted across incompatible currencies (CO1).
 */
public final class CurrencyMismatch extends RuntimeException {
    private static final long serialVersionUID = 1L;

    public CurrencyMismatch(Currency left, Currency right) {
        super("Currency mismatch: cannot combine " + left + " and " + right + " without explicit conversion");
    }
}
