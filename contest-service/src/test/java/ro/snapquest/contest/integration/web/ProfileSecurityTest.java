package ro.snapquest.contest.integration.web;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import ro.snapquest.contest.config.SecurityConfiguration;
import ro.snapquest.contest.controller.UserProfileController;
import ro.snapquest.contest.entity.UserProfile;
import ro.snapquest.contest.exception.ApiExceptionHandler;
import ro.snapquest.contest.exception.ProblemResponses;
import ro.snapquest.contest.exception.ProfileNotFoundException;
import ro.snapquest.contest.mapper.UserProfileMapper;
import ro.snapquest.contest.service.UserProfileService;

/** Web-layer integration tests for MVC and security; no live Keycloak or PostgreSQL. */
@Tag("integration")
@WebMvcTest(value = UserProfileController.class, properties = {
        "debug=false", "logging.level.root=WARN",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.example.invalid/realms/snapquest",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://keys.example.invalid/certs",
        "spring.security.oauth2.resourceserver.jwt.audiences=contest-service"})
@Import({SecurityConfiguration.class, ProblemResponses.class, UserProfileMapper.class,
        ApiExceptionHandler.class, ProfileSecurityTest.Keys.class})
class ProfileSecurityTest {
    private static final String ISSUER = "https://issuer.example.invalid/realms/snapquest";
    private static final KeyPair KEY = keyPair();
    @Autowired MockMvc mvc;
    @MockitoBean UserProfileService service;

    @TestConfiguration
    static class Keys {
        @Bean
        @Primary
        JwtDecoder signedTestDecoder() {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY.getPublic()).build();
            decoder.setJwtValidator(SecurityConfiguration.validators(ISSUER, "contest-service"));
            return decoder;
        }
    }

    @BeforeEach
    void profile() {
        UserProfile profile = new UserProfile("subject", "first-name", "first@example.invalid");
        ReflectionTestUtils.setField(profile, "id", UUID.randomUUID());
        when(service.getExisting("subject")).thenReturn(profile);
        when(service.initialize(anyString(), anyString(), anyString())).thenReturn(profile);
    }

    @Test
    void anonymousRequestsAreUnauthorized() throws Exception {
        mvc.perform(get("/api/v1/users/me")).andExpect(status().isUnauthorized())
                .andExpect(header().exists("WWW-Authenticate"));
        mvc.perform(put("/api/v1/users/me")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void malformedAndIncorrectlySignedTokensAreUnauthorized() throws Exception {
        reject("not-a-jwt");
        reject(token(ISSUER, "contest-service", Instant.now().plusSeconds(120), "subject", List.of("participant"), keyPair()));
    }

    @Test
    void expiredIssuerAudienceAndRequiredClaimsAreValidated() throws Exception {
        reject(token(ISSUER, "contest-service", Instant.now().minusSeconds(600), "subject", List.of("participant"), KEY));
        reject(token("https://wrong.example.invalid", "contest-service", Instant.now().plusSeconds(120), "subject", List.of("participant"), KEY));
        reject(token(ISSUER, "another-api", Instant.now().plusSeconds(120), "subject", List.of("participant"), KEY));
        reject(token(ISSUER, "contest-service", Instant.now().plusSeconds(120), null, List.of("participant"), KEY));
        reject(token(ISSUER, "contest-service", null, "subject", List.of("participant"), KEY));
    }

    @Test
    void tokenWithoutSnapQuestRoleIsForbiddenBeforeService() throws Exception {
        String jwt = token(ISSUER, "contest-service", Instant.now().plusSeconds(120), "subject", List.of("offline_access"), KEY);
        mvc.perform(put("/api/v1/users/me").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.status").value(403));
        verifyNoInteractions(service);
    }

    @ParameterizedTest
    @ValueSource(strings = {"participant", "organizer", "evaluator", "administrator"})
    void eachSnapQuestRoleCanReadOwnProfile(String role) throws Exception {
        String jwt = token(ISSUER, "contest-service", Instant.now().plusSeconds(120), "subject", List.of(role, "offline_access"), KEY);
        mvc.perform(get("/api/v1/users/me?userId=someone-else").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk()).andExpect(jsonPath("$.keycloakSubject").value("subject"))
                .andExpect(jsonPath("$.roles.length()").value(1)).andExpect(jsonPath("$.roles[0]").value(role))
                .andExpect(header().string("Cache-Control", "no-store"));
        verify(service).getExisting("subject");
        verify(service, never()).initialize(anyString(), anyString(), anyString());
    }

    @Test
    void putUsesOnlyVerifiedClaimsAndGetMissingDoesNotInitialize() throws Exception {
        String jwt = token(ISSUER, "contest-service", Instant.now().plusSeconds(120), "subject", List.of("participant"), KEY);
        mvc.perform(put("/api/v1/users/me?userId=someone-else").header("Authorization", "Bearer " + jwt)
                        .contentType("application/json")
                        .content("{\"keycloakSubject\":\"someone-else\",\"roles\":[\"administrator\"]}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.username").value("first-name"))
                .andExpect(jsonPath("$.keycloakSubject").value("subject"))
                .andExpect(jsonPath("$.roles[0]").value("participant"));
        verify(service).initialize("subject", "token-name", "token@example.invalid");
        when(service.getExisting("subject")).thenThrow(new ProfileNotFoundException());
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.status").value(404));
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://localhost:8088", "http://localhost:5173"})
    void allowedFrontendPreflightsRunBeforeAuthentication(String origin) throws Exception {
        for (String method : List.of("GET", "PUT")) {
            mvc.perform(options("/api/v1/users/me").header("Origin", origin)
                            .header("Access-Control-Request-Method", method)
                            .header("Access-Control-Request-Headers", "authorization,content-type"))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Access-Control-Allow-Origin", origin))
                    .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
        }
        verifyNoInteractions(service);
    }

    @Test
    void untrustedOriginMethodAndHeadersAreRejected() throws Exception {
        mvc.perform(options("/api/v1/users/me").header("Origin", "https://untrusted.example.invalid")
                        .header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isForbidden()).andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
        mvc.perform(options("/api/v1/users/me").header("Origin", "http://localhost:8088")
                        .header("Access-Control-Request-Method", "DELETE"))
                .andExpect(status().isForbidden());
        mvc.perform(options("/api/v1/users/me").header("Origin", "http://localhost:8088")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "X-Unapproved"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void corsAllowsFrontendToReadSuccessAndAuthenticationErrors() throws Exception {
        String jwt = token(ISSUER, "contest-service", Instant.now().plusSeconds(120), "subject", List.of("participant"), KEY);
        mvc.perform(get("/api/v1/users/me").header("Origin", "http://localhost:8088")
                        .header("Authorization", "Bearer " + jwt))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:8088"));
        mvc.perform(get("/api/v1/users/me").header("Origin", "http://localhost:8088"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:8088"));
    }

    private void reject(String jwt) throws Exception {
        mvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer " + jwt))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    private static String token(String issuer, String audience, Instant expiration, String subject,
                                List<String> roles, KeyPair key) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience))
                .issuedAt(Instant.now().minusSeconds(1200))
                .claim("preferred_username", "token-name").claim("email", "token@example.invalid")
                .claim("realm_access", Map.of("roles", roles));
        if (subject != null) claims.subject(subject);
        if (expiration != null) claims.expiresAt(expiration);
        RSAKey rsa = new RSAKey.Builder((RSAPublicKey) key.getPublic()).privateKey((RSAPrivateKey) key.getPrivate()).build();
        NimbusJwtEncoder encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsa)));
        return encoder.encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims.build())).getTokenValue();
    }

    private static KeyPair keyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception error) {
            throw new IllegalStateException(error);
        }
    }
}
