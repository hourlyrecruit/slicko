package com.slicko.auth.service;

import com.slicko.auth.dto.request.VerifyEmailRequest;
import com.slicko.auth.entity.User;
import com.slicko.auth.entity.VerificationToken;
import com.slicko.auth.repository.UserRepository;
import com.slicko.auth.repository.VerificationTokenRepository;
import com.slicko.auth.security.TokenHasher;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VerificationService {
    private final UserRepository userRepository;
    private final VerificationTokenRepository tokenRepository;
    private final OutboxService outboxService;
    private final EmailService emailService;

    public VerificationService(UserRepository userRepository, VerificationTokenRepository tokenRepository,
                               OutboxService outboxService, EmailService emailService) {
        this.userRepository = userRepository;
        this.tokenRepository = tokenRepository;
        this.outboxService = outboxService;
        this.emailService = emailService;
    }

    @Transactional
    public void verify(VerifyEmailRequest req) {
        VerificationToken t = tokenRepository.findByTokenHash(TokenHasher.sha256(req.token())).orElse(null);
        if (t == null || t.getVerifiedAt() != null) {
            throw new SlickoException(ErrorCode.CONFLICT, "Token already used");
        }
        if (t.getExpiresAt().isBefore(OffsetDateTime.now())) {
            throw new SlickoException(ErrorCode.VALIDATION_FAILED, "Token expired");
        }
        User user = userRepository.findById(t.getUserId()).orElseThrow();
        user.setEmailVerified(true);
        if (user.getStatus() == com.slicko.auth.enums.UserStatus.PENDING) {
            user.setStatus(com.slicko.auth.enums.UserStatus.ACTIVE);
        }
        userRepository.save(user);
        t.setVerifiedAt(OffsetDateTime.now());
        tokenRepository.save(t);
        outboxService.publishEmailVerified(user.getId(), user.getEmail());
    }

    public void resend(UUID userId) {
        IssuedToken issued = issueVerificationToken(userId);
        if (issued != null) {
            emailService.sendEmailVerification(issued.email(), issued.rawToken());
        }
    }

    @Transactional
    public IssuedToken issueVerificationToken(UUID userId) {
        User user = userRepository.findById(userId).orElseThrow();
        if (user.isEmailVerified()) return null;
        String raw = UUID.randomUUID().toString();
        VerificationToken t = new VerificationToken();
        t.setUserId(user.getId());
        t.setType("EMAIL");
        t.setTokenHash(TokenHasher.sha256(raw));
        t.setExpiresAt(OffsetDateTime.now().plusHours(24));
        tokenRepository.save(t);
        return new IssuedToken(user.getEmail(), raw);
    }

    public record IssuedToken(String email, String rawToken) {}
}
