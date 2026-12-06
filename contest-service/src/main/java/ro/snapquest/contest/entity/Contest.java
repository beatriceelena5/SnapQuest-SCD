package ro.snapquest.contest.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
@Table(name = "contests")
public class Contest {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organizer_id", nullable = false, updatable = false)
    private UserProfile organizer;

    @Column(nullable = false, length = 200)
    private String title;
    @Column(nullable = false, columnDefinition = "text")
    private String description;
    @Column(nullable = false, columnDefinition = "timestamp with time zone")
    private Instant registrationStartsAt;
    @Column(nullable = false, columnDefinition = "timestamp with time zone")
    private Instant registrationEndsAt;
    @Column(nullable = false, columnDefinition = "timestamp with time zone")
    private Instant judgingStartsAt;
    @Column(nullable = false, columnDefinition = "timestamp with time zone")
    private Instant judgingEndsAt;
    @Column(nullable = false)
    private Integer publicVoteLimit;
    @Column(nullable = false)
    private Boolean allowParticipantVoting;

    public Contest(UserProfile organizer, String title, String description, Instant registrationStartsAt,
                   Instant registrationEndsAt, Instant judgingStartsAt, Instant judgingEndsAt,
                   Integer publicVoteLimit, Boolean allowParticipantVoting) {
        this.organizer = organizer;
        this.title = title;
        this.description = description;
        this.registrationStartsAt = registrationStartsAt;
        this.registrationEndsAt = registrationEndsAt;
        this.judgingStartsAt = judgingStartsAt;
        this.judgingEndsAt = judgingEndsAt;
        this.publicVoteLimit = publicVoteLimit;
        this.allowParticipantVoting = allowParticipantVoting;
    }

}
