package com.klu.attendance.shared.domain;

import java.util.Objects;
import java.util.function.Function;

/**
 * Explicit Result type for expected control-flow outcomes vs programmer errors (CO4).
 *
 * @param <T> Success payload type
 * @param <E> Failure payload type (typically a sealed failure taxonomy)
 */
public sealed interface Result<T, E> permits Result.Ok, Result.Err {

    record Ok<T, E>(T value) implements Result<T, E> {
        public Ok {
            Objects.requireNonNull(value, "Ok value cannot be null");
        }
    }

    record Err<T, E>(E error) implements Result<T, E> {
        public Err {
            Objects.requireNonNull(error, "Err error cannot be null");
        }
    }

    static <T, E> Result<T, E> ok(T value) {
        return new Ok<>(value);
    }

    static <T, E> Result<T, E> err(E error) {
        return new Err<>(error);
    }

    default boolean isOk() {
        return this instanceof Ok<T, E>;
    }

    default boolean isErr() {
        return this instanceof Err<T, E>;
    }

    default <U> Result<U, E> map(Function<? super T, ? extends U> mapper) {
        Objects.requireNonNull(mapper, "mapper cannot be null");
        return switch (this) {
            case Ok<T, E>(T val) -> Result.ok(mapper.apply(val));
            case Err<T, E>(E err) -> Result.err(err);
        };
    }

    default <U> Result<U, E> flatMap(Function<? super T, ? extends Result<U, E>> mapper) {
        Objects.requireNonNull(mapper, "mapper cannot be null");
        return switch (this) {
            case Ok<T, E>(T val) -> mapper.apply(val);
            case Err<T, E>(E err) -> Result.err(err);
        };
    }

    default <R> R fold(Function<? super T, ? extends R> onOk, Function<? super E, ? extends R> onErr) {
        Objects.requireNonNull(onOk);
        Objects.requireNonNull(onErr);
        return switch (this) {
            case Ok<T, E>(T val) -> onOk.apply(val);
            case Err<T, E>(E err) -> onErr.apply(err);
        };
    }

    default T unwrapOrThrow(Function<? super E, ? extends RuntimeException> exceptionMapper) {
        return switch (this) {
            case Ok<T, E>(T val) -> val;
            case Err<T, E>(E err) -> throw exceptionMapper.apply(err);
        };
    }
}
