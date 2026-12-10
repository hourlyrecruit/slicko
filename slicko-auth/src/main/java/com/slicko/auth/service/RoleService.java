package com.slicko.auth.service;

import com.slicko.auth.dto.request.AssignRolesRequest;
import com.slicko.auth.dto.request.CreateRoleRequest;
import com.slicko.auth.dto.request.GrantRoleRequest;
import com.slicko.auth.dto.response.RoleResponse;
import com.slicko.auth.entity.Role;
import com.slicko.auth.entity.User;
import com.slicko.auth.entity.UserRole;
import com.slicko.auth.repository.RoleRepository;
import com.slicko.auth.repository.UserRepository;
import com.slicko.auth.repository.UserRoleRepository;
import com.slicko.common.error.ConflictException;
import com.slicko.common.error.NotFoundException;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RoleService {
    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final OutboxService outboxService;

    public RoleService(RoleRepository roleRepository, UserRepository userRepository,
                       UserRoleRepository userRoleRepository, OutboxService outboxService) {
        this.roleRepository = roleRepository;
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.outboxService = outboxService;
    }

    public List<RoleResponse> listRoles() {
        List<RoleResponse> out = new ArrayList<>();
        for (Role r : roleRepository.findAll()) {
            out.add(new RoleResponse(r.getId(), r.getName(), r.getName(), null));
        }
        return out;
    }

    @Transactional
    public RoleResponse createRole(CreateRoleRequest req) {
        if (roleRepository.findByName(req.code()).isPresent()) {
            throw new ConflictException("Role exists");
        }
        Role r = new Role();
        int nextId = roleRepository.findAll().stream().mapToInt(Role::getId).max().orElse(0) + 1;
        r.setId(nextId);
        r.setName(req.code());
        roleRepository.save(r);
        return new RoleResponse(r.getId(), r.getName(), r.getName(), req.description());
    }

    @Transactional
    public void assignRoles(UUID userId, AssignRolesRequest req) {
        User user = userRepository.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
        // validate roles exist
        List<String> requested = new ArrayList<>(req.roles());
        if (!requested.contains("CUSTOMER")) requested.add("CUSTOMER");
        for (String code : requested) {
            if (roleRepository.findByName(code).isEmpty()) {
                throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Invalid role");
            }
        }
        // clear existing
        for (UserRole ur : userRoleRepository.findByUserId(userId)) {
            userRoleRepository.delete(ur);
        }
        // grant requested
        List<String> newRoles = new ArrayList<>();
        for (String code : requested) {
            Role r = roleRepository.findByName(code).orElseThrow();
            if (!userRoleRepository.existsByUserIdAndRoleId(userId, r.getId())) {
                UserRole ur = new UserRole();
                ur.setUserId(userId);
                ur.setRoleId(r.getId());
                userRoleRepository.save(ur);
            }
            newRoles.add(code);
        }
        outboxService.publishUserRoleChanged(userId, newRoles, "GRANTED", null);
    }

    @Transactional
    public void grantRole(UUID userId, GrantRoleRequest req, String grantedBy) {
        Role r = roleRepository.findByName(req.roleCode())
                .orElseThrow(() -> new SlickoException(ErrorCode.VALIDATION_FAILED, "Invalid role"));
        if (userRoleRepository.existsByUserIdAndRoleId(userId, r.getId())) {
            return; // idempotent
        }
        UserRole ur = new UserRole();
        ur.setUserId(userId);
        ur.setRoleId(r.getId());
        if (grantedBy != null) {
            try { ur.setGrantedBy(UUID.fromString(grantedBy)); } catch (Exception ignored) {}
        }
        userRoleRepository.save(ur);
        // publish
        List<String> roles = new ArrayList<>();
        for (UserRole u : userRoleRepository.findByUserId(userId)) {
            roleRepository.findById(u.getRoleId()).ifPresent(role -> roles.add(role.getName()));
        }
        outboxService.publishUserRoleChanged(userId, roles, "GRANTED", req.roleCode());
    }

    @Transactional
    public void revokeRole(UUID userId, String roleCode) {
        Role r = roleRepository.findByName(roleCode).orElse(null);
        if (r == null) return;
        if (!userRoleRepository.existsByUserIdAndRoleId(userId, r.getId())) return;
        userRoleRepository.deleteByUserIdAndRoleId(userId, r.getId());
        List<String> roles = new ArrayList<>();
        for (UserRole u : userRoleRepository.findByUserId(userId)) {
            roleRepository.findById(u.getRoleId()).ifPresent(role -> roles.add(role.getName()));
        }
        outboxService.publishUserRoleChanged(userId, roles, "REVOKED", roleCode);
    }
}