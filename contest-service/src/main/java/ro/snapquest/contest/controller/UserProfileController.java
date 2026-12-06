package ro.snapquest.contest.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.RestController;
import ro.snapquest.contest.entity.UserProfile;
import ro.snapquest.contest.generated.api.UsersApi;
import ro.snapquest.contest.generated.dto.UserProfileResponse;
import ro.snapquest.contest.mapper.UserProfileMapper;
import ro.snapquest.contest.service.UserProfileService;

@RestController
@RequiredArgsConstructor
public class UserProfileController implements UsersApi {
    private final UserProfileService service;
    private final UserProfileMapper mapper;

    @Override
    public ResponseEntity<UserProfileResponse> initializeCurrentUserProfile() {
        JwtAuthenticationToken authentication = currentAuthentication();
        Jwt jwt = authentication.getToken();
        UserProfile profile = service.initialize(jwt.getSubject(), jwt.getClaimAsString("preferred_username"),
                jwt.getClaimAsString("email"));
        return response(mapper.toResponse(profile, authentication.getAuthorities()));
    }

    @Override
    public ResponseEntity<UserProfileResponse> getCurrentUserProfile() {
        JwtAuthenticationToken authentication = currentAuthentication();
        UserProfile profile = service.getExisting(authentication.getToken().getSubject());
        return response(mapper.toResponse(profile, authentication.getAuthorities()));
    }

    private JwtAuthenticationToken currentAuthentication() {
        return (JwtAuthenticationToken) SecurityContextHolder.getContext().getAuthentication();
    }

    private ResponseEntity<UserProfileResponse> response(UserProfileResponse body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.VARY, HttpHeaders.AUTHORIZATION).body(body);
    }
}
