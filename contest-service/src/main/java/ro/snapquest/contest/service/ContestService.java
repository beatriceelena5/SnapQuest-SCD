package ro.snapquest.contest.service;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.snapquest.contest.generated.dto.ContestCreateRequest;
import ro.snapquest.contest.generated.dto.ContestResponse;
import ro.snapquest.contest.mapper.ContestMapper;
import ro.snapquest.contest.repository.ContestRepository;
import ro.snapquest.contest.repository.UserProfileRepository;

@Service
@Transactional(readOnly = true)
public class ContestService {
    private final ContestRepository contests;
    private final UserProfileRepository profiles;
    private final ContestMapper mapper;
    private final Validator validator;

    public ContestService(ContestRepository contests, UserProfileRepository profiles,
                          ContestMapper mapper, Validator validator) {
        this.contests = contests;
        this.profiles = profiles;
        this.mapper = mapper;
        this.validator = validator;
    }

    @Transactional
    public ContestResponse create(String authenticatedSubject, ContestCreateRequest request) {
        var violations = validator.validate(request);
        if (!violations.isEmpty()) throw new ConstraintViolationException(violations);
        if (!request.getRegistrationStartsAt().toInstant().isBefore(request.getRegistrationEndsAt().toInstant())) {
            throw new InvalidContestException("registrationEndsAt trebuie sa fie dupa registrationStartsAt.");
        }
        if (!request.getJudgingStartsAt().toInstant().isBefore(request.getJudgingEndsAt().toInstant())) {
            throw new InvalidContestException("judgingEndsAt trebuie sa fie dupa judgingStartsAt.");
        }
        var organizer = profiles.findByKeycloakSubject(authenticatedSubject)
                .orElseThrow(OrganizerProfileRequiredException::new);
        var saved = contests.saveAndFlush(mapper.toEntity(request, organizer));
        // Map while the transaction is open; no entity/lazy relation reaches HTTP.
        return mapper.toResponse(saved);
    }

    public List<ContestResponse> list() {
        return contests.findAll().stream().map(mapper::toResponse).toList();
    }

    public ContestResponse get(UUID id) {
        return mapper.toResponse(contests.findById(id).orElseThrow(ContestNotFoundException::new));
    }
}
