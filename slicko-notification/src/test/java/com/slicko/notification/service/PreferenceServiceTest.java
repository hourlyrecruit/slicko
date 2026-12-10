package com.slicko.notification.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.slicko.notification.dto.request.PreferencesRequest;
import com.slicko.notification.entity.NotificationPreference;
import com.slicko.notification.enums.MessageCategory;
import com.slicko.notification.exception.NotificationErrorCode;
import com.slicko.notification.exception.NotificationException;
import com.slicko.notification.repository.PreferenceRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PreferenceServiceTest {
    private PreferenceRepository repo;
    private PreferenceService service;
    private final UUID user = UUID.randomUUID();

    @BeforeEach void setUp() {
        repo = mock(PreferenceRepository.class);
        when(repo.findByAuthUserId(any())).thenReturn(Optional.empty());
        when(repo.save(any())).thenAnswer(inv -> inv.getArgument(0));
        service = new PreferenceService(repo);
    }

    @Test void defaultsWhenNothingSaved() {
        var p = service.get(user);
        assertThat(p.emailTransactional()).isTrue();
        assertThat(p.emailMarketing()).isFalse();            // marketing requires explicit opt-in
        assertThat(p.orderUpdates()).isTrue();
        assertThat(p.productUpdates()).isTrue();
    }

    @Test void transactionalEmailCannotBeDisabled() {
        assertThatThrownBy(() -> service.update(user, new PreferencesRequest(false, null, null, null)))
                .isInstanceOf(NotificationException.class)
                .satisfies(e -> assertThat(((NotificationException) e).code()).isEqualTo(NotificationErrorCode.TRANSACTIONAL_EMAIL_REQUIRED));
    }

    @Test void updateChangesOnlySuppliedOptionalPreferences() {
        var p = service.update(user, new PreferencesRequest(null, true, false, null));
        assertThat(p.emailTransactional()).isTrue();
        assertThat(p.emailMarketing()).isTrue();
        assertThat(p.orderUpdates()).isFalse();
        assertThat(p.productUpdates()).isTrue();
    }

    @Test void essentialMessagesAlwaysAllowedOptionalOnesFollowPreferences() {
        NotificationPreference off = new NotificationPreference();
        off.setOrderUpdates(false);
        when(repo.findByAuthUserId(user)).thenReturn(Optional.of(off));
        assertThat(service.allows(user, MessageCategory.ESSENTIAL)).isTrue();
        assertThat(service.allows(user, MessageCategory.ORDER_UPDATES)).isFalse();
        assertThat(service.allows(user, MessageCategory.PRODUCT_UPDATES)).isTrue();
        assertThat(service.allows(user, MessageCategory.MARKETING)).isFalse();
    }
}
