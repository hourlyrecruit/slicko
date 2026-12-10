package com.slicko.seller.dto.request;

import com.slicko.seller.enums.DocumentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** Metadata of a document already uploaded to object storage. */
public record DocumentRequest(
        @NotNull DocumentType documentType,
        @NotBlank @Size(max = 512) String storageKey,
        @NotBlank @Size(max = 200) String fileName,
        @NotBlank @Size(max = 100) String contentType,
        @NotNull @Positive Long sizeBytes) {
}
