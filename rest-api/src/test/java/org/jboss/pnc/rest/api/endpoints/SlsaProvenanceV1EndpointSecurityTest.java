/*
 * SPDX-FileCopyrightText: Copyright © 2014 Red Hat, Inc., and individual contributors as indicated by the @author tags.
 * SPDX-License-Identifier: Apache-2.0
 */
package org.jboss.pnc.rest.api.endpoints;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.jboss.pnc.constants.UserRoles.USERS;
import static org.jboss.pnc.constants.UserRoles.USERS_ADMIN;
import static org.jboss.pnc.constants.UserRoles.USERS_ARTIFACT_READ;
import static org.jboss.pnc.constants.UserRoles.USERS_BUILD_READ;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.lang.reflect.Method;
import java.security.Principal;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import javax.ws.rs.ForbiddenException;
import javax.ws.rs.GET;
import javax.ws.rs.Path;
import javax.ws.rs.container.ContainerRequestContext;
import javax.ws.rs.container.ContainerRequestFilter;
import javax.ws.rs.container.ResourceInfo;
import javax.ws.rs.core.FeatureContext;
import javax.ws.rs.core.SecurityContext;

import org.jboss.resteasy.plugins.interceptors.RoleBasedSecurityFeature;
import org.jboss.resteasy.spi.ResteasyProviderFactory;
import org.junit.After;
import org.junit.Test;
import org.mockito.ArgumentCaptor;

/**
 * Exercises RESTEasy's real {@link RoleBasedSecurityFeature} against {@link SlsaProvenanceV1Endpoint}.
 *
 * Provenance looked up by build id must be reachable by a service account that only reads builds
 * ({@code USERS_BUILD_READ}); provenance looked up by artifact id or digest must be reachable by a service account that
 * only reads artifacts ({@code USERS_ARTIFACT_READ}). Every method must be reachable by regular users and admins.
 */
public class SlsaProvenanceV1EndpointSecurityTest {

    @After
    public void clearResteasyContext() {
        ResteasyProviderFactory.clearContextData();
    }

    @Test
    public void shouldCoverEveryProvenanceMethod() {
        assertThat(provenanceMethods()).extracting(Method::getName)
                .containsExactlyInAnyOrder(
                        "getFromArtifactId",
                        "getFromArtifactDigest",
                        "getFromBuildId",
                        "getFromArtifactIdRedacted",
                        "getFromArtifactDigestRedacted",
                        "getFromBuildIdRedacted");
    }

    @Test
    public void buildProvenanceShouldBeReachableOnlyWithBuildReadRole() throws Exception {
        assertThat(buildMethods()).hasSize(2);
        for (Method method : buildMethods()) {
            ContainerRequestFilter filter = authorizationFilterFor(method);

            assertThatCode(() -> applyWithRoles(filter, USERS_BUILD_READ)).as(method.getName())
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> applyWithRoles(filter, USERS_ARTIFACT_READ)).as(method.getName())
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    @Test
    public void artifactProvenanceShouldBeReachableOnlyWithArtifactReadRole() throws Exception {
        assertThat(artifactMethods()).hasSize(4);
        for (Method method : artifactMethods()) {
            ContainerRequestFilter filter = authorizationFilterFor(method);

            assertThatCode(() -> applyWithRoles(filter, USERS_ARTIFACT_READ)).as(method.getName())
                    .doesNotThrowAnyException();
            assertThatThrownBy(() -> applyWithRoles(filter, USERS_BUILD_READ)).as(method.getName())
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    @Test
    public void provenanceShouldBeReachableWithUsersAndAdminRoles() throws Exception {
        for (Method method : provenanceMethods()) {
            ContainerRequestFilter filter = authorizationFilterFor(method);

            assertThatCode(() -> applyWithRoles(filter, USERS)).as(method.getName()).doesNotThrowAnyException();
            assertThatCode(() -> applyWithRoles(filter, USERS_ADMIN)).as(method.getName())
                    .doesNotThrowAnyException();
        }
    }

    @Test
    public void provenanceShouldBeForbiddenWithoutAnyRole() throws Exception {
        for (Method method : provenanceMethods()) {
            ContainerRequestFilter filter = authorizationFilterFor(method);

            assertThatThrownBy(() -> applyWithRoles(filter)).as(method.getName())
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    private static List<Method> provenanceMethods() {
        return Arrays.stream(SlsaProvenanceV1Endpoint.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(GET.class))
                .collect(Collectors.toList());
    }

    private static List<Method> buildMethods() {
        return provenanceMethods().stream()
                .filter(m -> m.getAnnotation(Path.class).value().startsWith("/builds/"))
                .collect(Collectors.toList());
    }

    private static List<Method> artifactMethods() {
        return provenanceMethods().stream()
                .filter(m -> m.getAnnotation(Path.class).value().startsWith("/artifacts"))
                .collect(Collectors.toList());
    }

    /**
     * Runs RESTEasy's authorization feature over one endpoint method and returns the filter it registers. The
     * resource class is the interface carrying {@code @Path}, which is what RESTEasy resolves a resource to.
     */
    private ContainerRequestFilter authorizationFilterFor(final Method method) {
        ResourceInfo resourceInfo = new ResourceInfo() {
            @Override
            public Method getResourceMethod() {
                return method;
            }

            @Override
            public Class<?> getResourceClass() {
                return SlsaProvenanceV1Endpoint.class;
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
