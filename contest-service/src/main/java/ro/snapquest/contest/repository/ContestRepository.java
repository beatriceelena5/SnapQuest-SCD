package ro.snapquest.contest.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ro.snapquest.contest.entity.Contest;

public interface ContestRepository extends JpaRepository<Contest, UUID> {
}
