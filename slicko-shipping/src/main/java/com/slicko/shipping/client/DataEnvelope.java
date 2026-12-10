package com.slicko.shipping.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Standard success envelope {"data": ...} returned by the other services. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DataEnvelope<T>(T data) {}
