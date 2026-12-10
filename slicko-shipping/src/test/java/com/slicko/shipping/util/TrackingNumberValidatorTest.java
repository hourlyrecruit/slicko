package com.slicko.shipping.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class TrackingNumberValidatorTest {
    @Test void trackingNumberRules() {
        assertThat(TrackingNumberValidator.isValidNumber("DL123456789")).isTrue();
        assertThat(TrackingNumberValidator.isValidNumber("AB-12")).isTrue();
        assertThat(TrackingNumberValidator.isValidNumber("abc")).isFalse();          // < 4
        assertThat(TrackingNumberValidator.isValidNumber("AB 12")).isFalse();        // space
        assertThat(TrackingNumberValidator.isValidNumber("A".repeat(65))).isFalse(); // > 64
        assertThat(TrackingNumberValidator.isValidNumber(null)).isFalse();
    }

    @Test void trackingUrlMustBeHttpOrHttps() {
        assertThat(TrackingNumberValidator.isValidUrl("https://track.example.com/DL1")).isTrue();
        assertThat(TrackingNumberValidator.isValidUrl("http://track.example.com/DL1")).isTrue();
        assertThat(TrackingNumberValidator.isValidUrl("javascript:alert(1)")).isFalse();
        assertThat(TrackingNumberValidator.isValidUrl("ftp://x.example.com")).isFalse();
    }
}
