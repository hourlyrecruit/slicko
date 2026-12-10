
package com.slicko.catalog.service.impl;

import com.slicko.catalog.dto.request.CreateProductImageRequest;
import com.slicko.catalog.dto.response.ProductImageResponse;
import com.slicko.catalog.entity.Product;
import com.slicko.catalog.entity.ProductImage;
import com.slicko.catalog.exception.ResourceNotFoundException;
import com.slicko.catalog.repository.ProductImageRepository;
import com.slicko.catalog.repository.ProductRepository;
import com.slicko.catalog.service.ImageService;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ImageServiceImpl implements ImageService {

    private static final int MAX_IMAGES_PER_PRODUCT = 10;

    private final ProductImageRepository imageRepository;
    private final ProductRepository productRepository;

    public ImageServiceImpl(
        ProductImageRepository imageRepository,
        ProductRepository productRepository
    ) {
        this.imageRepository = imageRepository;
        this.productRepository = productRepository;
    }

    @Override
    public ProductImageResponse addImage(
        UUID productId,
        UUID sellerId,
        CreateProductImageRequest request
    ) {

        Product product = findSellerProduct(productId, sellerId);

        long imageCount = imageRepository.countByProductId(product.getId());

        if (imageCount >= MAX_IMAGES_PER_PRODUCT) {
            throw new IllegalArgumentException(
                "A product cannot have more than 10 images"
            );
        }

        validateObjectKey(request.objectKey());

        List<ProductImage> existingImages =
            imageRepository.findAllByProductIdOrderBySortOrderAscIdAsc(
                product.getId()
            );

        ProductImage image = new ProductImage();

        image.setProduct(product);
        image.setObjectKey(request.objectKey().trim());
        image.setAltText(normalizeAltText(request.altText()));
        image.setContentType(request.contentType().trim());
        image.setSizeBytes(request.sizeBytes());

        int sortOrder = request.sortOrder() != null
            ? request.sortOrder()
            : existingImages.size();

        image.setSortOrder(sortOrder);

        boolean isFirstImage = existingImages.isEmpty();

        boolean makePrimary = isFirstImage
            || Boolean.TRUE.equals(request.primaryImage());

        if (makePrimary) {
            existingImages.forEach(existing ->
                existing.setPrimaryImage(false)
            );

            image.setPrimaryImage(true);
        } else {
            image.setPrimaryImage(false);
        }

        ProductImage savedImage = imageRepository.save(image);

        return toResponse(savedImage);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProductImageResponse> getProductImages(
        UUID productId,
        UUID sellerId
    ) {

        Product product = findSellerProduct(productId, sellerId);

        return imageRepository
            .findAllByProductIdOrderBySortOrderAscIdAsc(product.getId())
            .stream()
            .map(this::toResponse)
            .toList();
    }

    @Override
    public ProductImageResponse setPrimaryImage(
        UUID productId,
        UUID imageId,
        UUID sellerId
    ) {

        Product product = findSellerProduct(productId, sellerId);

        List<ProductImage> images =
            imageRepository.findAllByProductIdOrderBySortOrderAscIdAsc(
                product.getId()
            );

        ProductImage selectedImage = images.stream()
            .filter(image -> image.getPublicId().equals(imageId))
            .findFirst()
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product image not found: " + imageId
            ));

        images.forEach(image ->
            image.setPrimaryImage(
                image.getId().equals(selectedImage.getId())
            )
        );

        return toResponse(selectedImage);
    }

    @Override
    public void deleteImage(
        UUID productId,
        UUID imageId,
        UUID sellerId
    ) {

        Product product = findSellerProduct(productId, sellerId);

        ProductImage image = imageRepository
            .findByPublicIdAndProductId(imageId, product.getId())
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product image not found: " + imageId
            ));

        boolean deletingPrimary = image.isPrimaryImage();

        imageRepository.delete(image);

        if (deletingPrimary) {

            List<ProductImage> remainingImages =
                imageRepository.findAllByProductIdOrderBySortOrderAscIdAsc(
                    product.getId()
                );

            if (!remainingImages.isEmpty()) {
                ProductImage nextPrimary = remainingImages.get(0);
                nextPrimary.setPrimaryImage(true);
            }
        }
    }

    @Override
    public void reorderImages(
        UUID productId,
        UUID sellerId,
        java.util.List<java.util.UUID> orderedImageIds
    ) {

        Product product = findSellerProduct(productId, sellerId);

        java.util.List<ProductImage> images =
            imageRepository.findAllByProductIdOrderBySortOrderAscIdAsc(
                product.getId()
            );

        for (int i = 0; i < orderedImageIds.size(); i++) {
            java.util.UUID imageId = orderedImageIds.get(i);
            for (ProductImage img : images) {
                if (img.getPublicId().equals(imageId)) {
                    img.setSortOrder(i);
                    imageRepository.save(img);
                }
            }
        }
    }

    private Product findSellerProduct(
        UUID productId,
        UUID sellerId
    ) {

        return productRepository
            .findByPublicIdAndSellerId(productId, sellerId)
            .orElseThrow(() -> new ResourceNotFoundException(
                "Product not found for seller: " + productId
            ));
    }

    private void validateObjectKey(String objectKey) {

        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException(
                "Image object key is required"
            );
        }

        if (objectKey.length() > 512) {
            throw new IllegalArgumentException(
                "Image object key cannot exceed 512 characters"
            );
        }
    }

    private String normalizeAltText(String altText) {

        if (altText == null || altText.isBlank()) {
            return null;
        }

        return altText.trim();
    }

    private ProductImageResponse toResponse(ProductImage image) {

        return new ProductImageResponse(
            image.getPublicId(),
            image.getProduct().getPublicId(),
            image.getObjectKey(),
            image.getAltText(),
            image.getSortOrder(),
            image.isPrimaryImage(),
            image.getCreatedAt()
        );
    }
}
