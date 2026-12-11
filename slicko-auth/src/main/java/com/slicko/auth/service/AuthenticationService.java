package com.slicko.auth.service;

import com.slicko.auth.dto.request.LoginRequest;
import com.slicko.auth.dto.response.TokenResponse;
import com.slicko.auth.entity.Permission;
import com.slicko.auth.entity.Role;
import com.slicko.auth.entity.User;
import com.slicko.auth.entity.UserRole;
import com.slicko.auth.enums.UserStatus;
import com.slicko.auth.infrastructure.client.SellerEligibilityClient;
import com.slicko.auth.repository.PermissionRepository;
import com.slicko.auth.repository.RolePermissionRepository;
import com.slicko.auth.repository.RoleRepository;
import com.slicko.auth.repository.UserRepository;
import com.slicko.auth.repository.UserRoleRepository;
import com.slicko.auth.security.JwtService;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthenticationService {
    private static final int MAX_FAILURES = 5;
    private static final long LOCK_MINUTES = 15;

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final PermissionRepository permissionRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenService tokenService;
    private final SellerEligibilityClient sellerClient;
    private final OutboxService outboxService;
    private final PlatformTransactionManager txManager;

    public AuthenticationService(UserRepository userRepository, UserRoleRepository userRoleRepository,
                                RoleRepository roleRepository, RolePermissionRepository rolePermissionRepository,
                                PermissionRepository permissionRepository, PasswordEncoder passwordEncoder,
                                JwtService jwtService, TokenService tokenService,
                                SellerEligibilityClient sellerClient, OutboxService outboxService,
                                PlatformTransactionManager txManager) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.roleRepository = roleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.permissionRepository = permissionRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tokenService = tokenService;
        this.sellerClient = sellerClient;
        this.outboxService = outboxService;
        this.txManager = txManager;
    }

    @Transactional
    public TokenResponse login(LoginRequest req, String ip, String userAgent) {
        String email = com.slicko.auth.util.EmailNormalizer.normalize(req.email());
        User user = userRepository.findByEmail(email).orElse(null);

        // timing: always verify password
        String hash = (user != null) ? user.getPasswordHash() : passwordEncoder.encode("dummy");
        boolean passwordOk = passwordEncoder.matches(req.password(), hash);

        if (user == null || !passwordOk) {
            if (user != null) {
                recordFailedLogin(user.getId());
            }
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Invalid credentials");
        }

        // lockout check
        if (user.getStatus() == UserStatus.LOCKED) {
            if (user.getLockedUntil() != null && user.getLockedUntil().isAfter(OffsetDateTime.now())) {
                throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Account locked");
            }
            // expired lock
            user.setStatus(UserStatus.ACTIVE);
            user.setFailedAttempts(0);
            user.setLockedUntil(null);
        }
        if (user.getStatus() == UserStatus.DEACTIVATED) {
            throw new SlickoException(ErrorCode.FORBIDDEN, "Account disabled");
        }

        // success
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        user.setLastLoginAt(OffsetDateTime.now());
        if (user.getStatus() == UserStatus.PENDING) {
            // allow login
        }
        userRepository.save(user);

        // resolve roles
        List<UserRole> urs = userRoleRepository.findByUserId(user.getId());
        List<String> roles = new ArrayList<>();
        for (UserRole ur : urs) {
            roleRepository.findById(ur.getRoleId()).ifPresent(r -> roles.add(r.getName()));
        }
        // seller status
        String sellerStatus = sellerClient.resolveSellerStatus(user.getId());
        if ("APPROVED".equals(sellerStatus)) {
            if (!roles.contains("SELLER")) roles.add("SELLER");
        } else {
            roles.remove("SELLER");
        }
        // permissions
        List<String> perms = new ArrayList<>();
        for (String r : roles) {
            Role role = roleRepository.findByName(r).orElse(null);
            if (role == null) continue;
            for (var rp : rolePermissionRepository.findAll()) {
                if (rp.getRoleId().equals(role.getId())) {
                    permissionRepository.findById(rp.getPermissionId()).ifPresent(p -> {
                        if (!perms.contains(p.getCode())) perms.add(p.getCode());
                    });
                }
            }
        }

        String access = jwtService.issueAccessToken(user.getId(), roles, perms, 900, user.getEmail());
        String refresh = tokenService.issueRefreshToken(user.getId(), ip, userAgent);

        return new TokenResponse(user.getId(), user.getEmail(), user.getStatus().name(),
                user.isEmailVerified(), roles, access, refresh, 900);
    }

    public void recordFailedLogin(UUID userId) {
        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tt.execute(status -> {
            User u = userRepository.findById(userId).orElse(null);
            if (u == null) return null;
            u.setFailedAttempts(u.getFailedAttempts() + 1);
            if (u.getFailedAttempts() >= MAX_FAILURES) {
                u.setLockedUntil(OffsetDateTime.now().plusMinutes(LOCK_MINUTES));
                u.setStatus(UserStatus.LOCKED);
                outboxService.publishAccountLocked(u.getId(), u.getEmail(), u.getLockedUntil(), u.getFailedAttempts());
            }
            userRepository.save(u);
            return null;
        });
    }
}