package ro.snapquest.contest.unit.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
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
import ro.snapquest.contest.service.ContestService;

/** Isolated service tests with mocked persistence dependencies. */
@Tag("unit")
class ContestServiceTest {
    private static final ValidatorFactory VALIDATION = Validation.buildDefaultValidatorFactory();
    private final ContestRepository contests = mock(ContestRepository.class);
    private final UserProfileRepository profiles = mock(UserProfileRepository.class);
    private final ContestMapper mapper = new ContestMapper();
    private final ContestService service = new ContestService(contests, profiles, mapper, VALIDATION.getValidator());
    private UserProfile organizer;
    private final UUID organizerId = UUID.randomUUID();

    @AfterAll static void closeValidator() { VALIDATION.close(); }

    @BeforeEach void setUp() {
        organizer = new UserProfile("verified-subject", "organizer", null);
        ReflectionTestUtils.setField(organizer, "id", organizerId);
        when(profiles.findByKeycloakSubject("verified-subject")).thenReturn(Optional.of(organizer));
        when(contests.saveAndFlush(any())).thenAnswer(call -> {
            Contest contest = call.getArgument(0);
            ReflectionTestUtils.setField(contest, "id", UUID.randomUUID());
            return contest;
        });
    }

    static ContestCreateRequest request() {
        return new ContestCreateRequest().title("Urban").description("Theme and contest rules.")
                .registrationStartsAt(OffsetDateTime.parse("2020-01-01T10:00:00+02:00"))
                .registrationEndsAt(OffsetDateTime.parse("2020-01-31T10:00:00+02:00"))
                .judgingStartsAt(OffsetDateTime.parse("2020-01-02T10:00:00+02:00"))
                .judgingEndsAt(OffsetDateTime.parse("2020-01-03T10:00:00+02:00"))
                .publicVoteLimit(1).allowParticipantVoting(false);
    }

    @Test void createsForExistingProfileAllowsPastOverlapAndIndependentIntervals() {
        ContestResponse result = service.create("verified-subject", request());
        assertNotNull(result.getId());
        assertEquals(organizerId, result.getOrganizerId());
        assertEquals("2020-01-01T08:00Z", result.getRegistrationStartsAt().toString());
        assertFalse(result.getAllowParticipantVoting());
        verify(profiles).findByKeycloakSubject("verified-subject");
        verify(contests).saveAndFlush(any());
        verify(profiles, never()).save(any());
    }

    @Test void missingProfileDoesNotCreateProfileOrContest() {
        when(profiles.findByKeycloakSubject("verified-subject")).thenReturn(Optional.empty());
        OrganizerProfileRequiredException error = assertThrows(OrganizerProfileRequiredException.class, () -> service.create("verified-subject", request()));
        assertTrue(error.getMessage().contains("PUT /api/v1/users/me"));
        verifyNoInteractions(contests);
        verify(profiles, never()).save(any());
    }

    @Test void rejectsEqualInstantsEvenWithDifferentOffsets() {
        ContestCreateRequest request = request().registrationEndsAt(OffsetDateTime.parse("2020-01-01T08:00:00Z"));
        assertThrows(InvalidContestException.class, () -> service.create("verified-subject", request));
        verifyNoInteractions(contests, profiles);
    }

    @Test void rejectsReversedOrEmptyIntervals() {
        ContestCreateRequest registration = request().registrationEndsAt(OffsetDateTime.parse("2019-12-31T23:00:00Z"));
        assertThrows(InvalidContestException.class, () -> service.create("verified-subject", registration));
        ContestCreateRequest judging = request().judgingEndsAt(request().getJudgingStartsAt());
        assertThrows(InvalidContestException.class, () -> service.create("verified-subject", judging));
        verifyNoInteractions(contests, profiles);
    }

    @Test void generatedConstraintsRejectBlankOversizedMissingAndInvalidValues() {
        for (ContestCreateRequest invalid : List.of(request().title(" \n\t"), request().description(" "),
                request().title("a".repeat(201)), request().description("a".repeat(5001)),
                request().publicVoteLimit(0), request().allowParticipantVoting(null),
                request().registrationStartsAt(null))) {
            assertThrows(ConstraintViolationException.class, () -> service.create("verified-subject", invalid));
        }
        verifyNoInteractions(contests, profiles);
    }

    @Test void generatedConstraintsAcceptExactTextBounds() {
        assertNotNull(service.create("verified-subject", request().title("a".repeat(200))
                .description("a".repeat(5000))).getId());
    }

    @Test void publicQueriesReturnPersistentEntitiesAndMissingIsNotFound() {
        Contest entity = mapper.toEntity(request(), organizer);
        UUID id = UUID.randomUUID();
        ReflectionTestUtils.setField(entity, "id", id);
        when(contests.findAll()).thenReturn(List.of());
        assertTrue(service.list().isEmpty());
        when(contests.findAll()).thenReturn(List.of(entity));
        when(contests.findById(id)).thenReturn(Optional.of(entity));
        assertEquals(id, service.list().getFirst().getId());
        assertEquals(organizerId, service.get(id).getOrganizerId());
        assertThrows(ContestNotFoundException.class, () -> service.get(UUID.randomUUID()));
        verify(contests, never()).saveAndFlush(any());
    }
}
