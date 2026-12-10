package com.slicko.catalog.service.impl;

import com.slicko.catalog.entity.Product;
import com.slicko.catalog.enums.ProductStatus;
import com.slicko.catalog.messaging.event.SellerLifecycleEvent;
import com.slicko.catalog.repository.ProductRepository;
import com.slicko.catalog.service.SellerLifecycleService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class SellerLifecycleServiceImpl implements SellerLifecycleService {

    private final ProductRepository productRepository;

    public SellerLifecycleServiceImpl(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Override
    public void handleSellerApproved(SellerLifecycleEvent event) {
        // Eligibility is re-checked on create/activate; no automatic changes.
    }

    @Override
    public void handleSellerSuspended(SellerLifecycleEvent event) {
        for (Product product : productRepository.findAllBySellerIdAndStatus(
                event.sellerId(), ProductStatus.ACTIVE)) {
            product.setStatus(ProductStatus.INACTIVE);
            productRepository.save(product);
        }
    }

    @Override
    public void handleSellerReinstated(SellerLifecycleEvent event) {
        // No automatic reactivation; seller reactivates manually.
    }
}
