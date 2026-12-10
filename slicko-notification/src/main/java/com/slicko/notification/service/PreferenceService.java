package com.slicko.notification.service;

import com.slicko.notification.dto.request.PreferencesRequest;
import com.slicko.notification.dto.response.PreferenceResponse;
import com.slicko.notification.entity.NotificationPreference;
import com.slicko.notification.enums.MessageCategory;
import com.slicko.notification.exception.NotificationErrorCode;
import com.slicko.notification.exception.NotificationException;
import com.slicko.notification.repository.PreferenceRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Preferences (F-NOT-05, F-NOT-08): transactional email can never be disabled; marketing requires explicit opt-in. */
@Service
public class PreferenceService {
    private final PreferenceRepository preferences;

    public PreferenceService(PreferenceRepository preferences) { this.preferences = preferences; }

    /** Effective preferences: stored values, or the documented defaults when the user never saved any. */
    @Transactional(readOnly = true)
    public PreferenceResponse get(UUID authUserId) {
        return preferences.findByAuthUserId(authUserId).map(this::toResponse).orElseGet(() -> toResponse(new NotificationPreference()));
    }

    @Transactional
    public PreferenceResponse update(UUID authUserId, PreferencesRequest r) {
        if (r.emailTransactional() != null && !r.emailTransactional()) {
            throw new NotificationException(NotificationErrorCode.TRANSACTIONAL_EMAIL_REQUIRED, "Transactional email cannot be disabled");
        }
        NotificationPreference p = preferences.findByAuthUserId(authUserId).orElseGet(() -> {
            NotificationPreference np = new NotificationPreference();
            np.setAuthUserId(authUserId);
            return np;
        });
        if (r.emailMarketing() != null) p.setEmailMarketing(r.emailMarketing());
        if (r.orderUpdates() != null) p.setOrderUpdates(r.orderUpdates());
        if (r.productUpdates() != null) p.setProductUpdates(r.productUpdates());
        return toResponse(preferences.save(p));
    }

    /** Whether a message of this category may be sent to the user. Essential messages are always sent. */
    @Transactional(readOnly = true)
    public boolean allows(UUID authUserId, MessageCategory category) {
        if (category == MessageCategory.ESSENTIAL) return true;
        if (authUserId == null) return category != MessageCategory.MARKETING;
        Optional<NotificationPreference> p = preferences.findByAuthUserId(authUserId);
        NotificationPreference pref = p.orElseGet(NotificationPreference::new);
        return switch (category) {
            case ORDER_UPDATES -> pref.isOrderUpdates();
            case PRODUCT_UPDATES -> pref.isProductUpdates();
            case MARKETING -> pref.isEmailMarketing();
            case ESSENTIAL -> true;
        };
    }

    private PreferenceResponse toResponse(NotificationPreference p) {
        return new PreferenceResponse(p.isEmailTransactional(), p.isEmailMarketing(), p.isOrderUpdates(), p.isProductUpdates());
    }
}
