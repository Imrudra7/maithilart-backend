package in.maithilart.notification.repository.template;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import in.maithilart.notification.entity.template.NotificationTemplate;

public interface NotificationTemplateRepository
        extends JpaRepository<NotificationTemplate, UUID>, JpaSpecificationExecutor<NotificationTemplate> {

    List<NotificationTemplate> findByTemplateKeyAndActive(String templateKey, Boolean active);

    Optional<NotificationTemplate> findFirstByTemplateKeyAndChannelAndActiveOrderByVersionDesc(
            String templateKey, String channel, Boolean active);

    Optional<NotificationTemplate> findFirstByTemplateKeyAndChannelOrderByVersionDesc(
            String templateKey, String channel);

    long countByActive(Boolean active);
}
