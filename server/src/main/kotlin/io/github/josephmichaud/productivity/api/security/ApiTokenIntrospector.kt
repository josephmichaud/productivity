package io.github.josephmichaud.productivity.api.security

import org.springframework.security.oauth2.core.DefaultOAuth2AuthenticatedPrincipal
import org.springframework.security.oauth2.core.OAuth2AuthenticatedPrincipal
import org.springframework.security.oauth2.server.resource.introspection.BadOpaqueTokenException
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector
import java.security.MessageDigest

/**
 * Decides whether a bearer token is valid. Spring Security's resource server support reads the
 * "Authorization: Bearer <token>" header and passes the token here; this accepts exactly the
 * configured API token. (With real logins, this would be swapped for JWT validation.)
 */
class ApiTokenIntrospector(apiToken: String) : OpaqueTokenIntrospector {

    private val expected = apiToken.toByteArray()

    override fun introspect(token: String): OAuth2AuthenticatedPrincipal {
        // Constant-time comparison, so response timing doesn't reveal how much of a guess was right
        if (!MessageDigest.isEqual(token.toByteArray(), expected)) {
            throw BadOpaqueTokenException("Invalid API token")
        }
        return DefaultOAuth2AuthenticatedPrincipal(CLIENT_NAME, mapOf("sub" to CLIENT_NAME), emptyList())
    }

    private companion object {
        const val CLIENT_NAME = "buffer-app" // every valid caller is one of my own apps
    }
}
