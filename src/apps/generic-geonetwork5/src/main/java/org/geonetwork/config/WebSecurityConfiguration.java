/*
 * SPDX-FileCopyrightText: 2001 FAO-UN and others <geonetwork@osgeo.org>
 * SPDX-License-Identifier: GPL-2.0-or-later
 */

package org.geonetwork.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.regex.Pattern;
import org.geonetwork.security.GeoNetworkOAuth2UserService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class WebSecurityConfiguration {

    // Browsers read "\" as "/" and drop tabs and newlines, so "/\host" can leave the site just like "//host"
    private static final Pattern RELATIVE_URL = Pattern.compile("^/(?![/\\\\\\s])");

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            GeoNetworkOAuth2UserService geoNetworkOAuth2UserService,
            ObjectProvider<ClientRegistrationRepository> clientRegistrations,
            @Value("${geonetwork.home:/}") String homeUrl)
            throws Exception {
        // All paths are open at URL level (also needed by the GN4 proxy, which does its own checks).
        // Access control is done with method security (@PreAuthorize) on the controllers,
        // see PreAuthorizeCoverageTest.
        http.csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(requests -> requests.requestMatchers(
                                "/",
                                "/home",
                                "/**",
                                "/ogcapi-records/**",
                                "/v3/api-docs/**",
                                "/swagger-ui/**",
                                "/swagger-ui.html")
                        .permitAll()
                        .anyRequest()
                        .authenticated())
                .formLogin(form -> form.loginPage("/home")
                        .loginProcessingUrl("/api/user/signin")
                        .successHandler((request, response, authentication) -> {
                            handleRedirectParam(request, response, homeUrl);
                        })
                        .permitAll())
                .httpBasic(basic ->
                        // No popup in browsers
                        basic.authenticationEntryPoint((request, response, authException) -> response.sendError(
                                HttpStatus.UNAUTHORIZED.value(), HttpStatus.UNAUTHORIZED.getReasonPhrase())))
                .logout(logout -> logout.logoutRequestMatcher(
                                PathPatternRequestMatcher.withDefaults().matcher("/api/user/signout"))
                        .logoutSuccessHandler((request, response, authentication) -> {
                            handleRedirectParam(request, response, homeUrl);
                        }));

        // Only available when at least one spring.security.oauth2.client.registration is configured
        if (clientRegistrations.getIfAvailable() != null) {
            http.oauth2Login(oauth -> oauth.permitAll()
                    .loginPage("/home")
                    .failureHandler((request, response, exception) ->
                            response.sendRedirect(request.getContextPath() + "/home?error"))
                    .userInfoEndpoint(
                            userInfo -> userInfo.oidcUserService(geoNetworkOAuth2UserService.oidcUserService())
                                    .userService(geoNetworkOAuth2UserService.userService())));
        }
        return http.build();
    }

    private static void handleRedirectParam(HttpServletRequest request, HttpServletResponse response, String homeUrl)
            throws IOException {
        String redirectUrl = request.getParameter("redirectUrl");
        response.sendRedirect(isSameSite(request, redirectUrl) ? redirectUrl : request.getContextPath() + homeUrl);
    }

    /** Relative URLs, or absolute ones on the same host (the GN4 UI sends the current page URL). */
    private static boolean isSameSite(HttpServletRequest request, String redirectUrl) {
        if (redirectUrl == null) {
            return false;
        }
        String siteUrl = ServletUriComponentsBuilder.fromRequestUri(request)
                .replacePath("/")
                .toUriString();
        return RELATIVE_URL.matcher(redirectUrl).find() || redirectUrl.startsWith(siteUrl);
    }
}
