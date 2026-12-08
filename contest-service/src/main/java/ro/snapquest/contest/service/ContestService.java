package ro.snapquest.contest.service;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ro.snapquest.contest.entity.Contest;
import ro.snapquest.contest.entity.UserProfile;
import ro.snapquest.contest.exception.ContestNotFoundException;
import ro.snapquest.contest.exception.InvalidContestException;
import ro.snapquest.contest.exception.OrganizerProfileRequiredException;
import ro.snapquest.contest.generated.dto.ContestCreateRequest;
import ro.snapquest.contest.generated.dto.ContestResponse;
import ro.snapquest.contest.mapper.ContestMapper;
import ro.snapquest.contest.repository.ContestRepository;
import ro.snapquest.contest.repository.UserProfileRepository;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ContestService {
    private final ContestRepository contests;
    private final UserProfileRepository profiles;
    private final ContestMapper mapper;
    private final Validator validator;

    @Transactional
    public ContestResponse create(String authenticatedSubject, ContestCreateRequest request) {
        Set<ConstraintViolation<ContestCreateRequest>> violations = validator.validate(request);
        if (!violations.isEmpty()) throw new ConstraintViolationException(violations);
        if (!request.getRegistrationStartsAt().toInstant().isBefore(request.getRegistrationEndsAt().toInstant())) {
            throw new InvalidContestException("registrationEndsAt must be after registrationStartsAt.");
        }
        if (!request.getJudgingStartsAt().toInstant().isBefore(request.getJudgingEndsAt().toInstant())) {
            throw new InvalidContestException("judgingEndsAt must be after judgingStartsAt.");
        }
        UserProfile organizer = profiles.findByKeycloakSubject(authenticatedSubject)
                .orElseThrow(OrganizerProfileRequiredException::new);
        Contest saved = contests.saveAndFlush(mapper.toEntity(request, organizer));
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
