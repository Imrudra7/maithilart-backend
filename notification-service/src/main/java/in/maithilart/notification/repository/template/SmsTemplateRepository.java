package in.maithilart.notification.repository.template;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import in.maithilart.notification.entity.template.SmsTemplate;

public interface SmsTemplateRepository extends JpaRepository<SmsTemplate, UUID> {
}