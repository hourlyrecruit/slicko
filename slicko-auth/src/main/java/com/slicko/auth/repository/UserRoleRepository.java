package com.slicko.auth.repository;

import com.slicko.auth.entity.UserRole;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRoleRepository extends JpaRepository<UserRole, com.slicko.auth.entity.UserRoleId> {
    List<UserRole> findByUserId(UUID userId);
    void deleteByUserIdAndRoleId(UUID userId, Integer roleId);
    boolean existsByUserIdAndRoleId(UUID userId, Integer roleId);
}