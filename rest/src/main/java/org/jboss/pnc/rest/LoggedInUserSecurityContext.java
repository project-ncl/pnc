/*
 * SPDX-FileCopyrightText: Copyright © 2014 Red Hat, Inc., and individual contributors as indicated by the @author tags.
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.pnc.rest;

import java.security.Principal;
import java.util.Set;

import javax.ws.rs.core.SecurityContext;

import org.jboss.pnc.facade.util.UserService;

/**
 * {@link SecurityContext} that widens the container's role check with the roles of the logged-in user.
 * <p>
 * The container identity only carries the roles Elytron's OIDC mechanism extracts from the access token, which are the
 * ones in the {@code realm_access} (or {@code resource_access}) claim. SSO providers that deliver the roles in the
 * {@code groups} claim leave that identity role-less, so RESTEasy's {@code resteasy.role.based.security} enforcement of
 * {@code @RolesAllowed} would reject every request. Falling back to {@link UserService}, which resolves the roles from
 * the token claims consistently across providers, makes the annotations work for both.
 * <p>
 * The delegate is consulted first, so behaviour is unchanged whenever the container already knows the role. The
 * fallback roles are fetched at most once per instance: resolving them re-reads the identity from the authentication
 * provider, and {@code @RolesAllowed} typically lists several roles.
 */
class LoggedInUserSecurityContext implements SecurityContext {

    private final SecurityContext delegate;

    private final UserService userService;

    private Set<String> loggedInUserRoles;

    /**
     * @param delegate the container-provided security context, may be null
     * @param userService used to resolve the roles the container identity does not carry
     */
    LoggedInUserSecurityContext(SecurityContext delegate, UserService userService) {
        this.delegate = delegate;
        this.userService = userService;
    }

    @Override
    public boolean isUserInRole(String role) {
        if (delegate != null && delegate.isUserInRole(role)) {
            return true;
        }
        if (loggedInUserRoles == null) {
            loggedInUserRoles = userService.getLoggedInUserRoles();
        }
        return loggedInUserRoles.contains(role);
    }

    @Override
    public Principal getUserPrincipal() {
        return delegate == null ? null : delegate.getUserPrincipal();
    }

    @Override
    public boolean isSecure() {
        return delegate != null && delegate.isSecure();
    }

    @Override
    public String getAuthenticationScheme() {
        return delegate == null ? null : delegate.getAuthenticationScheme();
    }
}
