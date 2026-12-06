package ro.snapquest.contest.integration.web;

import static org.mockito.ArgumentMatchers.*;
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
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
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
import org.springframework.test.web.servlet.MockMvc;
import ro.snapquest.contest.config.SecurityConfiguration;
import ro.snapquest.contest.controller.ContestController;
import ro.snapquest.contest.exception.ApiExceptionHandler;
import ro.snapquest.contest.exception.ContestExceptionHandler;
import ro.snapquest.contest.exception.ContestNotFoundException;
import ro.snapquest.contest.exception.InvalidContestException;
import ro.snapquest.contest.exception.OrganizerProfileRequiredException;
import ro.snapquest.contest.exception.ProblemResponses;
import ro.snapquest.contest.generated.dto.ContestResponse;
import ro.snapquest.contest.service.ContestService;
import tools.jackson.databind.ObjectMapper;

/** Web-layer integration tests for MVC and security; no live Keycloak or PostgreSQL. */
@Tag("integration")
@WebMvcTest(value = ContestController.class, properties = {
        "debug=false", "logging.level.root=WARN",
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://issuer.example.invalid/realms/snapquest",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://keys.example.invalid/certs",
        "spring.security.oauth2.resourceserver.jwt.audiences=contest-service",
        "snapquest.cors.allowed-origins=http://localhost:8088,http://localhost:5173"})
@Import({SecurityConfiguration.class, ProblemResponses.class, ContestExceptionHandler.class,
        ApiExceptionHandler.class, ContestSecurityTest.Keys.class})
class ContestSecurityTest {
    private static final String ISSUER = "https://issuer.example.invalid/realms/snapquest";
    private static final KeyPair KEY = keyPair();
    private static final UUID ID = UUID.randomUUID();
    private static final UUID ORGANIZER = UUID.randomUUID();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockitoBean ContestService service;

    @TestConfiguration static class Keys {
        @Bean @Primary JwtDecoder decoder() {
            NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) KEY.getPublic()).build();
            decoder.setJwtValidator(SecurityConfiguration.validators(ISSUER, "contest-service"));
            return decoder;
        }
    }

    @BeforeEach void setUp() {
        ContestResponse response = new ContestResponse().id(ID).organizerId(ORGANIZER).title("Urban").description("Description")
                .registrationStartsAt(OffsetDateTime.parse("2020-01-01T08:00:00Z"))
                .registrationEndsAt(OffsetDateTime.parse("2020-01-31T08:00:00Z"))
                .judgingStartsAt(OffsetDateTime.parse("2020-01-02T08:00:00Z"))
                .judgingEndsAt(OffsetDateTime.parse("2020-01-03T08:00:00Z"))
                .publicVoteLimit(1).allowParticipantVoting(false);
        when(service.create(eq("verified-subject"), any())).thenReturn(response);
        when(service.list()).thenReturn(List.of());
        when(service.get(ID)).thenReturn(response);
    }

    static Map<String, Object> body() {
        return new LinkedHashMap<>(Map.of("title", "Urban", "description", "Description",
                "registrationStartsAt", "2020-01-01T10:00:00+02:00", "registrationEndsAt", "2020-01-31T10:00:00+02:00",
                "judgingStartsAt", "2020-01-02T10:00:00+02:00", "judgingEndsAt", "2020-01-03T10:00:00+02:00",
                "publicVoteLimit", 1, "allowParticipantVoting", false));
    }

    @Test void anonymousReadsIncludeEmptyListAndDetails() throws Exception {
        mvc.perform(get("/api/v1/contests")).andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/v1/contests/" + ID)).andExpect(status().isOk())
                .andExpect(jsonPath("$.organizerId").value(ORGANIZER.toString()));
    }

    @Test void invalidTokenIsRejectedEvenOnPublicReads() throws Exception {
        for (String path : List.of("/api/v1/contests", "/api/v1/contests/" + ID)) {
            mvc.perform(get(path).header("Authorization", "Bearer invalid"))
                    .andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(service);
    }

    @Test void organizerCreatesWithLocationAndVerifiedSubject() throws Exception {
        mvc.perform(post("/api/v1/contests").contentType("application/json").content(json.writeValueAsString(body()))
                        .header("Authorization", "Bearer " + token("organizer")))
                .andExpect(status().isCreated()).andExpect(header().string("Location", "/api/v1/contests/" + ID))
                .andExpect(jsonPath("$.organizerId").value(ORGANIZER.toString()));
        verify(service).create(eq("verified-subject"), any());
    }

    @ParameterizedTest @ValueSource(strings = {"participant", "evaluator", "administrator"})
    void otherRolesCannotCreate(String role) throws Exception {
        mvc.perform(post("/api/v1/contests").contentType("application/json").content(json.writeValueAsString(body()))
                        .header("Authorization", "Bearer " + token(role))).andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test void anonymousAndInvalidTokensCannotCreate() throws Exception {
        mvc.perform(post("/api/v1/contests").contentType("application/json").content(json.writeValueAsString(body())))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/contests").contentType("application/json").content(json.writeValueAsString(body()))
                        .header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test void missingProfileIs409AndDoesNotRunInitialization() throws Exception {
        when(service.create(anyString(), any())).thenThrow(new OrganizerProfileRequiredException());
        mvc.perform(post("/api/v1/contests").contentType("application/json").content(json.writeValueAsString(body()))
                        .header("Authorization", "Bearer " + token("organizer")))
                .andExpect(status().isConflict()).andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("PUT /api/v1/users/me")));
    }

    @Test void validatesEveryRequiredFieldAndApprovedBounds() throws Exception {
        List<Map<String,Object>> cases = new ArrayList<>();
        for (String name : body().keySet()) {
            Map<String, Object> missing = body();
            missing.remove(name);
            cases.add(missing);
        }
        for (Map.Entry<String, Object> entry : Map.<String, Object>of("title", " \n\t", "description", " ", "publicVoteLimit", 0).entrySet()) {
            Map<String, Object> invalid = body();
            invalid.put(entry.getKey(), entry.getValue());
            cases.add(invalid);
        }
        Map<String, Object> longTitle = body();
        longTitle.put("title", "a".repeat(201));
        cases.add(longTitle);
        Map<String, Object> longDescription = body();
        longDescription.put("description", "a".repeat(5001));
        cases.add(longDescription);
        for (Map<String, Object> invalid : cases) {
            mvc.perform(post("/api/v1/contests").contentType("application/json").content(json.writeValueAsString(invalid))
                            .header("Authorization", "Bearer " + token("organizer"))).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test void malformedJsonMissingOffsetAndClientIdentityAre400() throws Exception {
        Map<String, Object> noOffset = body();
        noOffset.put("judgingStartsAt", "2020-01-02T10:00:00");
        Map<String, Object> forged = body();
        forged.put("organizerId", UUID.randomUUID().toString());
        for (String invalid : List.of("{", json.writeValueAsString(noOffset), json.writeValueAsString(forged))) {
            mvc.perform(post("/api/v1/contests").contentType("application/json").content(invalid)
                            .header("Authorization", "Bearer " + token("organizer"))).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }

    @Test void missingAndInvalidIdentifiersAre404And400() throws Exception {
        UUID missing = UUID.randomUUID();
        when(service.get(missing)).thenThrow(new ContestNotFoundException());
        mvc.perform(get("/api/v1/contests/"+missing)).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/contests/not-a-uuid")).andExpect(status().isBadRequest());
    }

    @Test void independentIntervalErrorsAre400() throws Exception {
        when(service.create(anyString(), any())).thenThrow(new InvalidContestException("registrationEndsAt must be after registrationStartsAt."));
        mvc.perform(post("/api/v1/contests").contentType("application/json").content(json.writeValueAsString(body()))
                        .header("Authorization", "Bearer " + token("organizer")))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("registrationEndsAt")));
    }

    @ParameterizedTest @ValueSource(strings = {"http://localhost:8088", "http://localhost:5173"})
    void corsAllowsOnlyNeededMethodsAndExactOrigins(String origin) throws Exception {
        mvc.perform(options("/api/v1/contests").header("Origin", origin)
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(get("/api/v1/contests").header("Origin", origin))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(options("/api/v1/contests").header("Origin", origin).header("Access-Control-Request-Method", "PUT"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/contests/" + ID).header("Origin", origin))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin));
        mvc.perform(options("/api/v1/contests/" + ID).header("Origin", origin)
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
        mvc.perform(options("/api/v1/contests").header("Origin", "https://untrusted.example.invalid")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    @Test void databaseConnectionFailureIs503WithoutPrivateDiagnostics() throws Exception {
        when(service.list()).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("private database diagnostic"));
        mvc.perform(get("/api/v1/contests")).andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private"))));
    }

    @Test void unexpectedFailureIs500WithoutPrivateDiagnostics() throws Exception {
        when(service.get(ID)).thenThrow(new IllegalStateException("private internal diagnostic"));
        mvc.perform(get("/api/v1/contests/" + ID)).andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("private"))));
    }

    private String token(String role) {
        JwtClaimsSet claims = JwtClaimsSet.builder().issuer(ISSUER).audience(List.of("contest-service"))
                .subject("verified-subject").issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(120))
                .claim("realm_access", Map.of("roles", List.of(role))).build();
        RSAKey rsa = new RSAKey.Builder((RSAPublicKey) KEY.getPublic()).privateKey((RSAPrivateKey) KEY.getPrivate()).build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(rsa)))
                .encode(JwtEncoderParameters.from(JwsHeader.with(SignatureAlgorithm.RS256).build(), claims)).getTokenValue();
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
