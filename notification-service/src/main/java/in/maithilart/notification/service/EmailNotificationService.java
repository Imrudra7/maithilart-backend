package in.maithilart.notification.service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationDelivery;
import in.maithilart.notification.entity.NotificationRecipient;
import in.maithilart.notification.entity.channel.EmailNotification;
import in.maithilart.notification.entity.template.EmailTemplate;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.NotificationRepository;
import in.maithilart.notification.repository.channel.EmailNotificationRepository;
import in.maithilart.notification.repository.template.EmailTemplateRepository;

@Service
public class EmailNotificationService {

    private final NotificationRepository notificationRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final EmailNotificationRepository emailNotificationRepository;
    private final EmailTemplateRepository emailTemplateRepository;
    private final TemplateRenderEngine renderEngine;

    public EmailNotificationService(
            NotificationRepository notificationRepository,
            NotificationRecipientRepository recipientRepository,
            NotificationDeliveryRepository deliveryRepository,
            EmailNotificationRepository emailNotificationRepository,
            EmailTemplateRepository emailTemplateRepository,
            TemplateRenderEngine renderEngine) {
        this.notificationRepository = notificationRepository;
        this.recipientRepository = recipientRepository;
        this.deliveryRepository = deliveryRepository;
        this.emailNotificationRepository = emailNotificationRepository;
        this.emailTemplateRepository = emailTemplateRepository;
        this.renderEngine = renderEngine;
    }

    @Transactional
    public void create(DeliveryRecord eventDelivery, NotificationTemplate notificationTemplate,
            Map<String, Object> payload) throws Exception {

        if (payload == null) {
            payload = Map.of();
        }

        EmailTemplate emailTemplate = emailTemplateRepository.findById(notificationTemplate.getId()).orElseThrow(
                () -> new MaithilException(MaithilConstants.FAILED_STATUS,
                        "Email template not found: " + notificationTemplate.getId()));

        String recipientEmail = renderEngine.resolveRecipientEmail(payload);
        if (recipientEmail == null) {
            throw new MaithilException(MaithilConstants.FAILED_STATUS,
                    "Email recipient is missing for event " + eventDelivery.getEventId()
                            + ". Expected one of: email, recipientEmail, userEmail, customerEmail, recipient, to");
        }

        String subject = renderEngine.render(emailTemplate.getSubject(), payload);
        String htmlBody = renderEngine.render(emailTemplate.getHtmlBody(), payload);
        String textBody = renderEngine.render(emailTemplate.getTextBody(), payload);

        UUID notificationId = UUID.randomUUID();

        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setEventId(eventDelivery.getEventId());
        notification.setChannel(notificationTemplate.getChannel());
        notification.setNotificationStatus(MaithilConstants.PENDING_STATUS);
        notification.setPriority(MaithilConstants.NORMAL);
        notificationRepository.save(notification);

        EmailNotification emailNotification = new EmailNotification();
        emailNotification.setNotificationId(notificationId);
        emailNotification.setSubject(subject);
        emailNotification.setHtmlBody(htmlBody);
        emailNotification.setTextBody(textBody);
        emailNotificationRepository.save(emailNotification);

        NotificationRecipient recipient = new NotificationRecipient();
        recipient.setRecipientIdId(UUID.randomUUID());
        recipient.setNotificationId(notificationId);
        recipient.setRecipient(recipientEmail);
        recipient.setRecipientType(MaithilConstants.TO);
        recipient.setRecipientStatus(MaithilConstants.ACTIVE);
        recipientRepository.save(recipient);

        NotificationDelivery notificationDelivery = new NotificationDelivery();
        notificationDelivery.setDeliveryId(UUID.randomUUID());
        notificationDelivery.setNotificationId(notificationId);
        notificationDelivery.setStatus(MaithilConstants.PENDING_STATUS);
        notificationDelivery.setAttemptCount(0);
        notificationDelivery.setMaxRetry(10);
        notificationDelivery.setNextRetryAt(Instant.now().plusSeconds(3));
        notificationDelivery.setCreatedAt(Instant.now());
        deliveryRepository.save(notificationDelivery);
    }
}
