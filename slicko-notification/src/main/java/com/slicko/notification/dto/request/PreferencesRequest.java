package com.slicko.notification.dto.request;

/** PUT /notification-preferences. emailTransactional may be sent but only as true; false returns 422. */
public record PreferencesRequest(Boolean emailTransactional, Boolean emailMarketing, Boolean orderUpdates, Boolean productUpdates) {}
