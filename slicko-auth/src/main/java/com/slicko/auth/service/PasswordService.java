package com.slicko.auth.service;

import com.slicko.auth.dto.request.ChangePasswordRequest;
import com.slicko.auth.dto.request.ForgotPasswordRequest;
import com.slicko.auth.dto.request.ResetPasswordRequest;
import com.slicko.auth.entity.PasswordResetToken;
import com.slicko.auth.entity.User;
import com.slicko.auth.repository.PasswordResetTokenRepository;
import com.slicko.auth.repository.UserRepository;
import com.slicko.auth.service.TokenService;
import com.slicko.auth.security.TokenHasher;
import com.slicko.auth.util.PasswordPolicy;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordService {
    private final UserRepository userRepository;
    private final PasswordResetTokenRepository tokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final OutboxService outboxService;
    private final TokenService tokenService;
    private final EmailService emailService;

    public PasswordService(UserRepository userRepository, PasswordResetTokenRepository tokenRepository,
                           PasswordEncoder passwordEncoder, OutboxService outboxService, TokenService tokenService,
                           EmailService emailService) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.outboxService = outboxService;
        this.tokenService = tokenService;
        this.emailService = emailService;
    }

    public void forgot(ForgotPasswordRequest req) {
        String email = com.slicko.auth.util.EmailNormalizer.normalize(req.email());
        IssuedToken issued = issueResetToken(email);
        if (issued != null) {
            emailService.sendPasswordReset(issued.email(), issued.rawToken());
        }
    }

    @Transactional
    public IssuedToken issueResetToken(String email) {
        User user = userRepository.findByEmail(email).orElse(null);
        if (user == null) return null; // no enumeration
        // create token
        String raw = UUID.randomUUID().toString();
        PasswordResetToken t = new PasswordResetToken();
        t.setUserId(user.getId());
        t.setTokenHash(TokenHasher.sha256(raw));
        t.setExpiresAt(OffsetDateTime.now().plusMinutes(30));
        tokenRepository.save(t);
        return new IssuedToken(user.getEmail(), raw);
    }

    @Transactional
    public void reset(ResetPasswordRequest req) {
        PasswordResetToken t = tokenRepository.findByTokenHash(TokenHasher.sha256(req.token())).orElse(null);
        if (t == null || t.getUsedAt() != null || t.getExpiresAt().isBefore(OffsetDateTime.now())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Invalid reset token");
        }
        if (!PasswordPolicy.isValid(req.newPassword())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Weak password");
        }
        User user = userRepository.findById(t.getUserId()).orElseThrow();
        if (passwordEncoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "New password must differ");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
        t.setUsedAt(OffsetDateTime.now());
        tokenRepository.save(t);
        // revoke all refresh tokens (end all sessions after reset)
        tokenService.revokeAll(user.getId());
        outboxService.publishPasswordResetCompleted(user.getId());
    }

    @Transactional
    public void change(UUID userId, ChangePasswordRequest req) {
        User user = userRepository.findById(userId).orElseThrow();
        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Invalid credentials");
        }
        if (!PasswordPolicy.isValid(req.newPassword())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Weak password");
        }
        if (passwordEncoder.matches(req.newPassword(), user.getPasswordHash())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "New password must differ");
        }
        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
    }

    public record IssuedToken(String email, String rawToken) {}
}
