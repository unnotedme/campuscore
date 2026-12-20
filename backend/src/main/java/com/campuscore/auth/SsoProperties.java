package com.campuscore.auth;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * SSO-01: OpenID Connect single sign-on, off by default. To turn it on, set campuscore.sso.enabled=true and
 * configure spring.security.oauth2.client.registration.{registrationId}.* for the identity provider.
 */
@ConfigurationProperties("campuscore.sso")
public record SsoProperties(boolean enabled, String registrationId, String label) {
    public SsoProperties {
        if (registrationId == null || registrationId.isBlank()) registrationId = "campus";
        if (label == null || label.isBlank()) label = "Sign in with your campus account";
    }
}
