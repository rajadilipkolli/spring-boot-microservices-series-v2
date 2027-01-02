/* Licensed under Apache-2.0 2023 */
package com.example.configserver.config;

import static org.springframework.security.config.Customizer.withDefaults;
import static org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher.pathPattern;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                // Allow authenticated clients to POST to the config encryption endpoints.
                .csrf(
                        csrf ->
                                csrf.ignoringRequestMatchers(
                                        pathPattern(HttpMethod.POST, "/encrypt"),
                                        pathPattern(HttpMethod.POST, "/encrypt/{name}/{profiles}"),
                                        pathPattern(HttpMethod.POST, "/decrypt"),
                                        pathPattern(HttpMethod.POST, "/decrypt/{name}/{profiles}")))
                .authorizeHttpRequests(
                        requests ->
                                requests.requestMatchers("/actuator/health/**")
                                        .permitAll()
                                        .anyRequest()
                                        .authenticated())
                .httpBasic(withDefaults());
        return http.build();
    }
}
