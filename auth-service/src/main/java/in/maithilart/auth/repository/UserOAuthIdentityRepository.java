package in.maithilart.auth.repository;

import in.maithilart.auth.entity.UserOAuthIdentity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserOAuthIdentityRepository extends JpaRepository<UserOAuthIdentity, UUID> {

    Optional<UserOAuthIdentity> findByProviderAndProviderUserId(String provider, String providerUserId);

    List<UserOAuthIdentity> findByUserId(UUID userId);
}
