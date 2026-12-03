/*
 * SPDX-FileCopyrightText: Copyright © 2014 Red Hat, Inc., and individual contributors as indicated by the @author tags.
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.pnc.rest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.jboss.pnc.constants.UserRoles.USERS;
import static org.jboss.pnc.constants.UserRoles.USERS_ADMIN;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Collections;

import javax.ws.rs.core.SecurityContext;

import org.jboss.pnc.facade.util.UserService;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;

@RunWith(MockitoJUnitRunner.Silent.class)
public class LoggedInUserSecurityContextTest {

    @Mock
    private SecurityContext delegate;

    @Mock
    private UserService userService;

    @Test
    public void shouldAcceptRoleCarriedByTheContainerIdentity() {
        when(delegate.isUserInRole(USERS)).thenReturn(true);

        assertThat(securityContext().isUserInRole(USERS)).isTrue();
        verify(userService, never()).getLoggedInUserRoles();
    }

    @Test
    public void shouldAcceptRoleOnlyKnownToTheLoggedInUser() {
        when(delegate.isUserInRole(USERS)).thenReturn(false);
        when(userService.getLoggedInUserRoles()).thenReturn(Collections.singleton(USERS));

        assertThat(securityContext().isUserInRole(USERS)).isTrue();
    }

    @Test
    public void shouldRejectRoleUnknownToBothSources() {
        when(delegate.isUserInRole(USERS_ADMIN)).thenReturn(false);
        when(userService.getLoggedInUserRoles()).thenReturn(Collections.singleton(USERS));

        assertThat(securityContext().isUserInRole(USERS_ADMIN)).isFalse();
    }

    @Test
    public void shouldResolveLoggedInUserRolesOnlyOnce() {
        when(userService.getLoggedInUserRoles()).thenReturn(Collections.singleton(USERS));
        LoggedInUserSecurityContext securityContext = securityContext();

        securityContext.isUserInRole(USERS_ADMIN);
        securityContext.isUserInRole(USERS);

        verify(userService, times(1)).getLoggedInUserRoles();
    }

    @Test
    public void shouldFallBackToLoggedInUserWithoutContainerContext() {
        when(userService.getLoggedInUserRoles()).thenReturn(Collections.singleton(USERS));

        assertThat(new LoggedInUserSecurityContext(null, userService).isUserInRole(USERS)).isTrue();
    }

    private LoggedInUserSecurityContext securityContext() {
        return new LoggedInUserSecurityContext(delegate, userService);
    }
}
