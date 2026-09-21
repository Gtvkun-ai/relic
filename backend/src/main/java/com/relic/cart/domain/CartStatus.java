package com.relic.cart.domain;

/** Trạng thái vòng đời tối thiểu của cart; CHECKED_OUT sẽ được Ordering V5 sử dụng. */
public enum CartStatus {
    ACTIVE,
    CHECKED_OUT
}
