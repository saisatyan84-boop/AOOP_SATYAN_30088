package com.klu.attendance.shared.domain;

import java.util.Objects;

/**
 * Closed set of supported currencies for employee allowances and overtime settlements (CO1).
 */
public enum Currency {
    INR(2, "₹", "Indian Rupee"),
    USD(2, "$", "US Dollar"),
    EUR(2, "€", "Euro");

    private final int minorUnits;
    private final String symbol;
    private final String displayName;

    Currency(int minorUnits, String symbol, String displayName) {
        if (minorUnits < 0) {
            throw new IllegalArgumentException("minorUnits must be >= 0");
        }
        this.minorUnits = minorUnits;
        this.symbol = Objects.requireNonNull(symbol);
        this.displayName = Objects.requireNonNull(displayName);
    }

    public int minorUnits() {
        return minorUnits;
    }

    public String symbol() {
        return symbol;
    }

    public String displayName() {
        return displayName;
    }

    public long factor() {
        long f = 1;
        for (int i = 0; i < minorUnits; i++) {
            f *= 10;
        }
        return f;
    }
}
