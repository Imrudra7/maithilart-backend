package in.maithilart.notification.service;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationDelivery;
import in.maithilart.notification.entity.NotificationRecipient;
import in.maithilart.notification.entity.channel.SmsNotification;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.entity.template.SmsTemplate;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.NotificationRepository;
import in.maithilart.notification.repository.channel.SmsNotificationRepository;
import in.maithilart.notification.repository.template.SmsTemplateRepository;

@Service
public class SmsNotificationService {

    private static final Logger log = LoggerFactory.getLogger(SmsNotificationService.class);

    private final NotificationRepository notificationRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final SmsNotificationRepository smsNotificationRepository;
    private final SmsTemplateRepository smsTemplateRepository;
    private final TemplateRenderEngine renderEngine;

    public SmsNotificationService(
            NotificationRepository notificationRepository,
            NotificationRecipientRepository recipientRepository,
            NotificationDeliveryRepository deliveryRepository,
            SmsNotificationRepository smsNotificationRepository,
            SmsTemplateRepository smsTemplateRepository,
            TemplateRenderEngine renderEngine) {
        this.notificationRepository = notificationRepository;
        this.recipientRepository = recipientRepository;
        this.deliveryRepository = deliveryRepository;
        this.smsNotificationRepository = smsNotificationRepository;
        this.smsTemplateRepository = smsTemplateRepository;
        this.renderEngine = renderEngine;
    }

    @Transactional
    public void create(DeliveryRecord eventDelivery, NotificationTemplate notificationTemplate,
            Map<String, Object> payload) {

        if (payload == null) {
            payload = Map.of();
        }

        String recipientPhone = renderEngine.resolveRecipientPhone(payload);
        if (recipientPhone == null) {
            log.info("Skipping SMS notification for event={} (no customer phone number present)",
                    eventDelivery.getEventType());
            return;
        }

        SmsTemplate template = smsTemplateRepository.findById(notificationTemplate.getId()).orElseThrow(
                () -> new MaithilException(MaithilConstants.FAILED_STATUS,
                        "SMS template not found: " + notificationTemplate.getId()));

        String renderedMessage = renderEngine.render(template.getMessage(), payload);

        UUID notificationId = UUID.randomUUID();

        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setEventId(eventDelivery.getEventId());
        notification.setChannel(MaithilConstants.SMS);
        notification.setNotificationStatus(MaithilConstants.PENDING_STATUS);
        notification.setPriority(MaithilConstants.NORMAL);
        notificationRepository.save(notification);

        SmsNotification smsNotification = new SmsNotification();
        smsNotification.setNotificationId(notificationId);
        smsNotification.setMessage(renderedMessage);
        smsNotificationRepository.save(smsNotification);

        NotificationRecipient recipient = new NotificationRecipient();
        recipient.setRecipientIdId(UUID.randomUUID());
        recipient.setNotificationId(notificationId);
        recipient.setRecipient(recipientPhone);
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
