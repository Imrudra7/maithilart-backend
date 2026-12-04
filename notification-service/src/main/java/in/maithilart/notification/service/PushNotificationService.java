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
import in.maithilart.notification.entity.channel.PushNotification;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.entity.template.PushTemplate;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.NotificationRepository;
import in.maithilart.notification.repository.channel.PushNotificationRepository;
import in.maithilart.notification.repository.template.PushTemplateRepository;

@Service
public class PushNotificationService {

    private static final Logger log = LoggerFactory.getLogger(PushNotificationService.class);

    private final NotificationRepository notificationRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final PushNotificationRepository pushNotificationRepository;
    private final PushTemplateRepository pushTemplateRepository;
    private final TemplateRenderEngine renderEngine;

    public PushNotificationService(
            NotificationRepository notificationRepository,
            NotificationRecipientRepository recipientRepository,
            NotificationDeliveryRepository deliveryRepository,
            PushNotificationRepository pushNotificationRepository,
            PushTemplateRepository pushTemplateRepository,
            TemplateRenderEngine renderEngine) {
        this.notificationRepository = notificationRepository;
        this.recipientRepository = recipientRepository;
        this.deliveryRepository = deliveryRepository;
        this.pushNotificationRepository = pushNotificationRepository;
        this.pushTemplateRepository = pushTemplateRepository;
        this.renderEngine = renderEngine;
    }

    @Transactional
    public void create(DeliveryRecord eventDelivery, NotificationTemplate notificationTemplate,
            Map<String, Object> payload) {

        if (payload == null) {
            payload = Map.of();
        }

        String target = renderEngine.resolvePushTarget(payload);
        if (target == null) {
            log.info("Skipping PUSH notification for event={} (no userId/device target)",
                    eventDelivery.getEventType());
            return;
        }

        PushTemplate template = pushTemplateRepository.findById(notificationTemplate.getId()).orElseThrow(
                () -> new MaithilException(MaithilConstants.FAILED_STATUS,
                        "Push template not found: " + notificationTemplate.getId()));

        UUID notificationId = UUID.randomUUID();

        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setEventId(eventDelivery.getEventId());
        notification.setChannel(MaithilConstants.PUSH);
        notification.setNotificationStatus(MaithilConstants.PENDING_STATUS);
        notification.setPriority(MaithilConstants.NORMAL);
        notificationRepository.save(notification);

        PushNotification pushNotification = new PushNotification();
        pushNotification.setNotificationId(notificationId);
        pushNotification.setTitle(renderEngine.render(template.getTitle(), payload));
        pushNotification.setBody(renderEngine.render(template.getBody(), payload));
        pushNotification.setImageUrl(renderEngine.render(template.getImageUrl(), payload));
        pushNotification.setDeepLink(renderEngine.render(template.getDeepLink(), payload));
        pushNotificationRepository.save(pushNotification);

        NotificationRecipient recipient = new NotificationRecipient();
        recipient.setRecipientIdId(UUID.randomUUID());
        recipient.setNotificationId(notificationId);
        recipient.setRecipient(target);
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
