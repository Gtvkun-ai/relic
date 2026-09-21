package com.relic.ordering.domain;

/**
 * V5 cố ý giữ state machine nhỏ.
 * PENDING_CONFIRMATION giữ reservation; CONFIRMED commit stock; CANCELLED release reservation.
 */
public enum OrderStatus {
    PENDING_CONFIRMATION,
    CONFIRMED,
    CANCELLED
}
