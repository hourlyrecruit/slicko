package com.slicko.auth.repository;

import com.slicko.auth.entity.RolePermission;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RolePermissionRepository extends JpaRepository<RolePermission, com.slicko.auth.entity.RolePermissionId> {
}