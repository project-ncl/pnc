/*
 * SPDX-FileCopyrightText: Copyright © 2014 Red Hat, Inc., and individual contributors as indicated by the @author tags.
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.pnc.rest.api.endpoints;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.jboss.pnc.constants.UserRoles.USERS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.security.Principal;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import javax.ws.rs.ForbiddenException;
import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerRequestFilter;
import javax.ws.rs.container.ResourceInfo;
import javax.ws.rs.core.FeatureContext;
import javax.ws.rs.core.SecurityContext;

import org.jboss.pnc.rest.api.parameters.BuildsFilterParameters;
import org.jboss.pnc.rest.api.parameters.PageParameters;
import org.jboss.resteasy.plugins.interceptors.RoleBasedSecurityFeature;
import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.junit.After;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

/**
 * Exercises RESTEasy's real {@link RoleBasedSecurityFeature} against {@link UserEndpoint} to pin down which methods
 * the interface-level {@code @RolesAllowed} actually guards.
 *
 * {@code /users/current}, {@code /users/login} and {@code /users/logout} must stay reachable by an authenticated
 * caller that holds no PNC role: the first is identity introspection the UI calls to discover its own roles, and the
 * other two are declared {@code **} (any authenticated user) in rest/src/main/webconfig/auth/web.xml. Authentication
 * itself is still enforced upstream by SecurityConstraintFilter, which returns 401 for anonymous callers.
 */
public class UserEndpointSecurityTest {

    @After
    public void clearResteasyContext() {
        ResteasyProviderFactory.clearContextData();
    }

    @Test
    public void getCurrentUserShouldBeReachableWithoutAnyRole() throws Exception {
        ContainerRequestFilter filter = authorizationFilterFor("getCurrentUser");

        assertThatCode(() -> applyWithRoles(filter)).doesNotThrowAnyException();
    }

    @Test
    public void loginRedirectShouldBeReachableWithoutAnyRole() throws Exception {
        ContainerRequestFilter filter = authorizationFilterFor("loginAndRedirect", String.class);

        assertThatCode(() -> applyWithRoles(filter)).doesNotThrowAnyException();
    }

    @Test
    public void logoutRedirectShouldBeReachableWithoutAnyRole() throws Exception {
        ContainerRequestFilter filter = authorizationFilterFor("logoutAndRedirect", String.class);

        assertThatCode(() -> applyWithRoles(filter)).doesNotThrowAnyException();
    }

    @Test
    public void getBuildsShouldBeForbiddenWithoutAnyRole() throws Exception {
        ContainerRequestFilter filter = authorizationFilterFor(
                "getBuilds",
                String.class,
                PageParameters.class,
                BuildsFilterParameters.class);

        assertThatThrownBy(() -> applyWithRoles(filter)).isInstanceOf(ForbiddenException.class);
    }

    @Test
    public void getBuildsShouldBeReachableWithUsersRole() throws Exception {
        ContainerRequestFilter filter = authorizationFilterFor(
                "getBuilds",
                String.class,
                PageParameters.class,
                BuildsFilterParameters.class);

        assertThatCode(() -> applyWithRoles(filter, USERS)).doesNotThrowAnyException();
    }

    /**
     * Runs RESTEasy's authorization feature over one endpoint method and returns the filter it registers.
     *
     * The resource class is the {@code UserEndpoint} interface rather than the {@code *EndpointImpl}, because that is
     * what RESTEasy resolves a resource to: the type carrying {@code @Path}.
     */
    private ContainerRequestFilter authorizationFilterFor(String methodName, Class<?>... parameterTypes)
            throws NoSuchMethodException {
        final Method method = UserEndpoint.class.getMethod(methodName, parameterTypes);
        ResourceInfo resourceInfo = new ResourceInfo() {
            @Override
            public Method getResourceMethod() {
                return method;
            }

            @Override
            public Class<?> getResourceClass() {
                return UserEndpoint.class;
            }
        };

        FeatureContext featureContext = mock(FeatureContext.class);
        new RoleBasedSecurityFeature().configure(resourceInfo, featureContext);

        ArgumentCaptor<Object> registered = ArgumentCaptor.forClass(Object.class);
        verify(featureContext).register(registered.capture());
        return (ContainerRequestFilter) registered.getValue();
    }

    /** Applies the filter as an authenticated caller granted exactly {@code roles}. */
    private void applyWithRoles(ContainerRequestFilter filter, String... roles) throws Exception {
        final Set<String> granted = new HashSet<>(Arrays.asList(roles));
        ResteasyProviderFactory.pushContext(SecurityContext.class, new SecurityContext() {
            @Override
            public Principal getUserPrincipal() {
                return () -> "test-user";
            }

            @Override
            public boolean isUserInRole(String role) {
                return granted.contains(role);
            }

            @Override
            public boolean isSecure() {
                return true;
            }

            @Override
            public String getAuthenticationScheme() {
                return "OIDC";
            }
        });

        filter.filter(mock(ContainerRequestContext.class));
    }
}
