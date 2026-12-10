package com.slicko.auth.service;

import com.slicko.auth.dto.response.IdentityResponse;
import com.slicko.auth.entity.User;
import com.slicko.auth.entity.UserRole;
import com.slicko.auth.repository.PermissionRepository;
import com.slicko.auth.repository.RolePermissionRepository;
import com.slicko.auth.repository.RoleRepository;
import com.slicko.auth.repository.UserRepository;
import com.slicko.auth.repository.UserRoleRepository;
import com.slicko.common.error.NotFoundException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class IdentityQueryService {
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionRepository permissionRepository;

    public IdentityQueryService(UserRepository userRepository, UserRoleRepository userRoleRepository,
                                RoleRepository roleRepository, RolePermissionRepository rolePermissionRepository,
                                PermissionRepository permissionRepository) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionRepository = permissionRepository;
    }

    @Transactional(readOnly = true)
    public IdentityResponse getIdentity(UUID userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
        List<String> roles = new ArrayList<>();
        for (UserRole ur : userRoleRepository.findByUserId(userId)) {
            roleRepository.findById(ur.getRoleId()).ifPresent(r -> roles.add(r.getName()));
        }
        List<String> perms = new ArrayList<>();
        for (String r : roles) {
            roleRepository.findByName(r).ifPresent(role -> {
                for (var rp : rolePermissionRepository.findAll()) {
                    if (rp.getRoleId().equals(role.getId())) {
                        permissionRepository.findById(rp.getPermissionId()).ifPresent(p -> {
                            if (!perms.contains(p.getCode())) perms.add(p.getCode());
                        });
                    }
                }
            });
        }
        return new IdentityResponse(user.getId(), user.getEmail(), user.getStatus().name(),
                roles, perms, user.isEmailVerified());
    }
}