package ro.snapquest.contest.mapper;

import java.time.ZoneOffset;
import org.springframework.stereotype.Component;
import ro.snapquest.contest.entity.Contest;
import ro.snapquest.contest.entity.UserProfile;
import ro.snapquest.contest.generated.dto.ContestCreateRequest;
import ro.snapquest.contest.generated.dto.ContestResponse;

@Component
public class ContestMapper {
    public Contest toEntity(ContestCreateRequest request, UserProfile organizer) {
        return new Contest(organizer, request.getTitle(), request.getDescription(),
                request.getRegistrationStartsAt().toInstant(), request.getRegistrationEndsAt().toInstant(),
                request.getJudgingStartsAt().toInstant(), request.getJudgingEndsAt().toInstant(),
                request.getPublicVoteLimit(), request.getAllowParticipantVoting());
    }

    public ContestResponse toResponse(Contest contest) {
        return new ContestResponse().id(contest.getId()).organizerId(contest.getOrganizer().getId())
                .title(contest.getTitle()).description(contest.getDescription())
                .registrationStartsAt(contest.getRegistrationStartsAt().atOffset(ZoneOffset.UTC))
                .registrationEndsAt(contest.getRegistrationEndsAt().atOffset(ZoneOffset.UTC))
                .judgingStartsAt(contest.getJudgingStartsAt().atOffset(ZoneOffset.UTC))
                .judgingEndsAt(contest.getJudgingEndsAt().atOffset(ZoneOffset.UTC))
                .publicVoteLimit(contest.getPublicVoteLimit()).allowParticipantVoting(contest.getAllowParticipantVoting());
    }
}
