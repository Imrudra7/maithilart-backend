package in.maithilart.user.repository;

import java.time.Instant;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.user.entity.UserActivityEvent;

public interface UserActivityEventRepository extends JpaRepository<UserActivityEvent, UUID> {

    Page<UserActivityEvent> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);

    Page<UserActivityEvent> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByCreatedAtBefore(Instant cutoff);

    long deleteByCreatedAtBefore(Instant cutoff);
}
