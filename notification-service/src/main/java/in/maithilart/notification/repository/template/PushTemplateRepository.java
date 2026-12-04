package in.maithilart.notification.repository.template;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.notification.entity.template.PushTemplate;

public interface PushTemplateRepository extends JpaRepository<PushTemplate, UUID> {
}