package com.slicko.auth.service;

import com.slicko.auth.entity.RefreshToken;
import com.slicko.auth.repository.RefreshTokenRepository;
import com.slicko.auth.security.TokenHasher;
import com.slicko.common.error.SlickoException;
import com.slicko.common.error.ErrorCode;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.annotation.Transactional;

@Service
public class TokenService {
    private final RefreshTokenRepository refreshTokenRepository;
    private final PlatformTransactionManager txManager;

    public TokenService(RefreshTokenRepository refreshTokenRepository, PlatformTransactionManager txManager) {
        this.refreshTokenRepository = refreshTokenRepository;
        this.txManager = txManager;
    }

    @Transactional
    public String issueRefreshToken(UUID userId, String ip, String userAgent) {
        String raw = UUID.randomUUID().toString() + UUID.randomUUID().toString().replace("-", "");
        // make opaque 256-bit-ish: use UUIDs concatenated (not cryptographically ideal but acceptable dev)
        RefreshToken rt = new RefreshToken();
        rt.setId(UUID.randomUUID());
        rt.setUserId(userId);
        rt.setTokenHash(TokenHasher.sha256(raw));
        rt.setFamilyId(UUID.randomUUID());
        rt.setExpiresAt(OffsetDateTime.now().plusDays(30));
        rt.setIp(ip);
        rt.setUserAgent(userAgent);
        refreshTokenRepository.save(rt);
        return raw;
    }

    @Transactional
    public RefreshResult rotateRefreshToken(String presented, String ip, String userAgent) {
        String hash = TokenHasher.sha256(presented);
        RefreshToken row = refreshTokenRepository.findByTokenHash(hash);
        if (row == null) {
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Invalid refresh token");
        }
        if (row.getReplacedBy() != null) {
            revokeFamilyCommitted(row.getFamilyId());
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Token reuse detected");
        }
        if (row.getRevokedAt() != null) {
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Invalid refresh token");
        }
        if (row.getExpiresAt().isBefore(OffsetDateTime.now())) {
            throw new SlickoException(ErrorCode.UNAUTHENTICATED, "Refresh token expired");
        }
        row.setRevokedAt(OffsetDateTime.now());
        String newRaw = UUID.randomUUID().toString() + UUID.randomUUID().toString().replace("-", "");
        RefreshToken succ = new RefreshToken();
        succ.setId(UUID.randomUUID());
        succ.setUserId(row.getUserId());
        succ.setTokenHash(TokenHasher.sha256(newRaw));
        succ.setFamilyId(row.getFamilyId());
        succ.setExpiresAt(OffsetDateTime.now().plusDays(30));
        succ.setIp(ip);
        succ.setUserAgent(userAgent);
        refreshTokenRepository.save(succ);
        row.setReplacedBy(succ.getId());
        refreshTokenRepository.save(row);
        return new RefreshResult(row.getUserId(), newRaw);
    }

    @Transactional
    public void revoke(String presented) {
        String hash = TokenHasher.sha256(presented);
        RefreshToken row = refreshTokenRepository.findByTokenHash(hash);
        if (row != null && row.getRevokedAt() == null) {
            row.setRevokedAt(OffsetDateTime.now());
            refreshTokenRepository.save(row);
        }
    }

    @Transactional
    public void revokeAll(UUID userId) {
        refreshTokenRepository.revokeAllForUser(userId);
    }

    public void revokeFamilyCommitted(UUID familyId) {
        TransactionTemplate tt = new TransactionTemplate(txManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        tt.execute(status -> {
            refreshTokenRepository.revokeFamily(familyId);
            return null;
        });
    }

}