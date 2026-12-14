package com.example.mens_clothing_store.user.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.security.core.GrantedAuthority;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserPrincipalTest {

    @ParameterizedTest
    @EnumSource(UserRole.class)
    void knownRoleMapsToExactlyOnePrefixedAuthority(UserRole role) {
        UserPrincipal principal = new UserPrincipal(userWithRole(role));

        assertThat(authorityNames(principal))
                .containsExactly("ROLE_" + role.name());
    }

    @Test
    void customerMapsToRoleCustomer() {
        UserPrincipal principal = new UserPrincipal(userWithRole(UserRole.CUSTOMER));

        assertThat(authorityNames(principal)).containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void managerMapsToRoleManager() {
        UserPrincipal principal = new UserPrincipal(userWithRole(UserRole.MANAGER));

        assertThat(authorityNames(principal)).containsExactly("ROLE_MANAGER");
    }

    @Test
    void adminMapsToRoleAdmin() {
        UserPrincipal principal = new UserPrincipal(userWithRole(UserRole.ADMIN));

        assertThat(authorityNames(principal)).containsExactly("ROLE_ADMIN");
    }

    @Test
    void missingRoleGrantsNoAuthorities() {
        Users userWithoutRole = mock(Users.class);
        when(userWithoutRole.getRole()).thenReturn(null);

        UserPrincipal principal = new UserPrincipal(userWithoutRole);

        assertThat(principal.getAuthorities()).isEmpty();
    }

    @Test
    void roleAuthorityIsNotGrantedImplicitly() {
        UserPrincipal principal = new UserPrincipal(userWithRole(UserRole.CUSTOMER));

        assertThat(authorityNames(principal))
                .doesNotContain("ROLE_ADMIN", "ROLE_MANAGER", "ADMIN", "MANAGER");
    }

    @Test
    void enabledUserIsReportedAsEnabled() {
        UserPrincipal principal = new UserPrincipal(userWithRole(UserRole.CUSTOMER));

        assertThat(principal.isEnabled()).isTrue();
    }

    @Test
    void disabledUserIsReportedAsDisabled() {
        Users user = userWithRole(UserRole.CUSTOMER);
        user.disable();

        UserPrincipal principal = new UserPrincipal(user);

        assertThat(principal.isEnabled()).isFalse();
    }

    private static Users userWithRole(UserRole role) {
        Users user = Users.register(
                "user@example.com",
                "+79990000000",
                "encoded-password"
        );
        user.changeRole(role);
        return user;
    }

    private static List<String> authorityNames(UserPrincipal principal) {
        return principal.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .toList();
    }
}
