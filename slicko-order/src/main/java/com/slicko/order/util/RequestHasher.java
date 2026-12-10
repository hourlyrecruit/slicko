package com.slicko.order.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

@Component
public class RequestHasher {

    private final ObjectMapper objectMapper;

    public RequestHasher(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String hash(Object request) {

        try {
            byte[] canonicalJson =
                objectMapper.writeValueAsBytes(request);

            MessageDigest digest =
                MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(canonicalJson);

            return HexFormat.of().formatHex(hash);

        } catch (JsonProcessingException |
                 NoSuchAlgorithmException exception) {

            throw new IllegalStateException(
                "Unable to calculate request hash",
                exception
            );
        }
    }
}
