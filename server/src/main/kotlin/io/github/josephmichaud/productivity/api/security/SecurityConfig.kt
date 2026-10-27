package io.github.josephmichaud.productivity.api.security

import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpServletResponse
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.MediaType
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity
import org.springframework.security.config.http.SessionCreationPolicy
import org.springframework.security.core.AuthenticationException
import org.springframework.security.oauth2.server.resource.introspection.OpaqueTokenIntrospector
import org.springframework.security.oauth2.server.resource.web.BearerTokenAuthenticationEntryPoint
import org.springframework.security.web.SecurityFilterChain

/** Every request needs the API token as a bearer token, except the health check that hosting platforms call. */
@Configuration
@EnableWebSecurity
@EnableConfigurationProperties(BufferProperties::class)
class SecurityConfig {

    private val bearerEntryPoint = BearerTokenAuthenticationEntryPoint()

    @Bean
    fun apiTokenIntrospector(properties: BufferProperties): OpaqueTokenIntrospector = ApiTokenIntrospector(properties.apiToken)

    @Bean
    fun securityFilterChain(http: HttpSecurity, introspector: OpaqueTokenIntrospector): SecurityFilterChain = http
        // Stateless token auth: no sessions, cookies or login pages, so CSRF protection doesn't apply
        .csrf { it.disable() }
        .httpBasic { it.disable() }
        .formLogin { it.disable() }
        .logout { it.disable() }
        .sessionManagement { it.sessionCreationPolicy(SessionCreationPolicy.STATELESS) }
        .authorizeHttpRequests {
            it.requestMatchers("/actuator/health").permitAll()
            it.anyRequest().authenticated()
        }
        // Spring reads "Authorization: Bearer <token>" and asks the introspector whether it's valid
        .oauth2ResourceServer {
            it.opaqueToken { token -> token.introspector(introspector) }
            it.authenticationEntryPoint(::unauthorized) // wrong or malformed token
        }
        .exceptionHandling { it.authenticationEntryPoint(::unauthorized) } // no token at all
        .build()

    /**
     * 401 with the standard WWW-Authenticate header (set by Spring's bearer entry point, e.g.
     * `Bearer error="invalid_token"`), plus the same ProblemDetail JSON body as the API's other errors.
     */
    private fun unauthorized(request: HttpServletRequest, response: HttpServletResponse, e: AuthenticationException) {
        bearerEntryPoint.commence(request, response, e)
        response.contentType = MediaType.APPLICATION_PROBLEM_JSON_VALUE
        response.writer.write(
            """{"type":"about:blank","title":"Unauthorized","status":401,"detail":"Missing or invalid API token","instance":"${request.requestURI}"}"""
        )
    }
}
