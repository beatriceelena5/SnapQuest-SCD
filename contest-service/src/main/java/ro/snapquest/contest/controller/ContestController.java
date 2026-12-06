package ro.snapquest.contest.controller;

import java.net.URI;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.RestController;
import ro.snapquest.contest.generated.api.ContestsApi;
import ro.snapquest.contest.generated.dto.ContestCreateRequest;
import ro.snapquest.contest.generated.dto.ContestResponse;
import ro.snapquest.contest.service.ContestService;

@RestController
@RequiredArgsConstructor
public class ContestController implements ContestsApi {
    private final ContestService service;

    @Override
    public ResponseEntity<ContestResponse> createContest(ContestCreateRequest request) {
        JwtAuthenticationToken authentication = (JwtAuthenticationToken) SecurityContextHolder.getContext().getAuthentication();
        ContestResponse response = service.create(authentication.getToken().getSubject(), request);
        return ResponseEntity.created(URI.create("/api/v1/contests/" + response.getId()))
                .cacheControl(CacheControl.noStore()).body(response);
    }

    @Override
    public ResponseEntity<List<ContestResponse>> listContests() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.list());
    }

    @Override
    public ResponseEntity<ContestResponse> getContest(UUID contestId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.get(contestId));
    }
}
