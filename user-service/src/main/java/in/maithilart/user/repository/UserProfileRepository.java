package in.maithilart.user.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.user.entity.UserProfile;

public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {
	
	Optional<UserProfile> findById(UUID userId);
}