package com.slicko.auth.service;

import com.slicko.auth.dto.request.RegisterRequest;
import com.slicko.auth.dto.response.TokenResponse;
import com.slicko.auth.entity.Role;
import com.slicko.auth.entity.User;
import com.slicko.auth.entity.UserRole;
import com.slicko.auth.repository.RoleRepository;
import com.slicko.auth.repository.UserRepository;
import com.slicko.auth.repository.UserRoleRepository;
import com.slicko.auth.security.JwtService;
import com.slicko.auth.security.TokenHasher;
import com.slicko.auth.util.EmailNormalizer;
import com.slicko.auth.util.PasswordPolicy;
import com.slicko.common.error.ConflictException;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.ErrorCode;
import java.util.List;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistrationService {
    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserRoleRepository userRoleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenService tokenService;
    private final OutboxService outboxService;

    public RegistrationService(UserRepository userRepository, RoleRepository roleRepository,
                              UserRoleRepository userRoleRepository, PasswordEncoder passwordEncoder,
                              JwtService jwtService, TokenService tokenService, OutboxService outboxService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.userRoleRepository = userRoleRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.tokenService = tokenService;
        this.outboxService = outboxService;
    }

    @Transactional
    public TokenResponse register(RegisterRequest req, String ip, String userAgent) {
        String email = EmailNormalizer.normalize(req.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("Email already registered");
        }
        if (!PasswordPolicy.isValid(req.password())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Weak password");
        }
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setStatus(com.slicko.auth.enums.UserStatus.PENDING);
        user = userRepository.save(user);

        Role customerRole = roleRepository.findByName("CUSTOMER")
                .orElseThrow(() -> new IllegalStateException("CUSTOMER role missing"));
        UserRole ur = new UserRole();
        ur.setUserId(user.getId());
        ur.setRoleId(customerRole.getId());
        userRoleRepository.save(ur);

        // issue tokens
        List<String> roles = List.of("CUSTOMER");
        List<String> perms = List.of("product:read");
        String access = jwtService.issueAccessToken(user.getId(), roles, perms, 900, user.getEmail());
        String refresh = tokenService.issueRefreshToken(user.getId(), ip, userAgent);

        outboxService.publishUserRegistered(user.getId(), user.getEmail(), req.firstName(), req.lastName());

        return new TokenResponse(user.getId(), user.getEmail(), user.getStatus().name(),
                user.isEmailVerified(), roles, access, refresh, 900);
    }
}