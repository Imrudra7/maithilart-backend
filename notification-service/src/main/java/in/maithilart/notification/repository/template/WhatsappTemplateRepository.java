package in.maithilart.notification.repository.template;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.notification.entity.template.WhatsappTemplate;

public interface WhatsappTemplateRepository extends JpaRepository<WhatsappTemplate, UUID> {
}