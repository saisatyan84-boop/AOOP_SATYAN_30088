package com.klu.attendance.shared.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * VALUE OBJECT (CO1): Exact currency-aware Money stored as integer minor units ({@code long}).
 *
 * <p><b>Class Invariants:</b>
 * <ul>
 *   <li>{@code currency != null}.</li>
 *   <li>No IEEE-754 {@code double} or {@code float} is ever used in representation or arithmetic.</li>
 *   <li>Operations check arithmetic overflow via {@link Math#addExact}, {@link Math#subtractExact},
 *       and {@link Math#multiplyExact}.</li>
 *   <li>Value equality depends strictly on {@code (minorUnits, currency)}, making {@code Money}
 *       a safe cache and map key.</li>
 * </ul>
 */
@DomainAnnotations.ValueObject
public final class Money implements Comparable<Money> {

    private final long minorUnits;
    private final Currency currency;

    private Money(long minorUnits, Currency currency) {
        this.minorUnits = minorUnits;
        this.currency = Objects.requireNonNull(currency, "Currency cannot be null");
    }

    public static Money ofMinor(long minorUnits, Currency currency) {
        return new Money(minorUnits, currency);
    }

    public static Money rupees(long rupees) {
        return new Money(Math.multiplyExact(rupees, Currency.INR.factor()), Currency.INR);
    }

    public static Money zero(Currency currency) {
        return new Money(0L, currency);
    }

    public long minorUnits() {
        return minorUnits;
    }

    public Currency currency() {
        return currency;
    }

    public boolean isNegative() {
        return minorUnits < 0;
    }

    public boolean isZero() {
        return minorUnits == 0;
    }

    public Money plus(Money other) {
        requireSameCurrency(other);
        return new Money(Math.addExact(this.minorUnits, other.minorUnits), this.currency);
    }

    public Money minus(Money other) {
        requireSameCurrency(other);
        return new Money(Math.subtractExact(this.minorUnits, other.minorUnits), this.currency);
    }

    public Money times(int multiplier) {
        return new Money(Math.multiplyExact(this.minorUnits, multiplier), this.currency);
    }

    /**
     * Exact penny-preserving allocation across {@code parts} buckets.
     *
     * @pre {@code parts >= 1}
     * @post returned immutable list has size {@code parts} and sums strictly to {@code this}.
     */
    public List<Money> allocate(int parts) {
        if (parts <= 0) {
            throw new IllegalArgumentException("parts must be >= 1, got: " + parts);
        }
        long base = this.minorUnits / parts;
        long remainder = Math.abs(this.minorUnits % parts);
        long sign = this.minorUnits < 0 ? -1L : 1L;
        List<Money> shares = new ArrayList<>(parts);
        for (int i = 0; i < parts; i++) {
            long extra = (i < remainder) ? sign : 0L;
            shares.add(new Money(base + extra, this.currency));
        }
        return Collections.unmodifiableList(shares);
    }

    private void requireSameCurrency(Money other) {
        Objects.requireNonNull(other, "Other Money cannot be null");
        if (this.currency != other.currency) {
            throw new CurrencyMismatch(this.currency, other.currency);
        }
    }

    @Override
    public int compareTo(Money other) {
        requireSameCurrency(other);
        return Long.compare(this.minorUnits, other.minorUnits);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof Money other)) return false;
        return this.minorUnits == other.minorUnits && this.currency == other.currency;
    }

    @Override
    public int hashCode() {
        return Objects.hash(minorUnits, currency);
    }

    @Override
    public String toString() {
        long factor = currency.factor();
        long absMinor = Math.abs(minorUnits);
        long major = absMinor / factor;
        long frac = absMinor % factor;
        String sign = minorUnits < 0 ? "-" : "";
        if (currency.minorUnits() == 0) {
            return sign + currency.symbol() + major;
        }
        return sign + currency.symbol() + major + "." + String.format("%0" + currency.minorUnits() + "d", frac);
    }
}
