package com.slicko.user.service;

import com.slicko.user.entity.CustomerProfile;
import com.slicko.user.repository.CustomerProfileRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerQueryService {
    private final CustomerProfileRepository profileRepo;

    public CustomerQueryService(CustomerProfileRepository profileRepo) {
        this.profileRepo = profileRepo;
    }

    @Transactional(readOnly = true)
    public Page<CustomerProfile> search(String q, Pageable pageable) {
        return profileRepo.search(q, pageable);
    }
}