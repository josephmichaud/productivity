package io.github.josephmichaud.productivity.api

import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.boot.webmvc.test.autoconfigure.MockMvcBuilderCustomizer
import org.springframework.context.annotation.Bean
import org.springframework.http.HttpHeaders
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get

/** Makes every MockMvc request in a test send the configured API token, like the real apps do. */
@TestConfiguration(proxyBeanMethods = false)
class ApiTokenTestConfiguration {

    @Bean
    fun sendApiToken(@Value("\${buffer.api-token}") apiToken: String) = MockMvcBuilderCustomizer { builder ->
        builder.defaultRequest(get("/").header(HttpHeaders.AUTHORIZATION, "Bearer $apiToken"))
    }
}
