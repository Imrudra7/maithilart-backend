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
import in.maithilart.notification.entity.channel.WhatsappNotification;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.entity.template.WhatsappTemplate;
import in.maithilart.notification.repository.NotificationDeliveryRepository;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.NotificationRepository;
import in.maithilart.notification.repository.channel.WhatsappNotificationRepository;
import in.maithilart.notification.repository.template.WhatsappTemplateRepository;

@Service
public class WhatsappNotificationService {

    private static final Logger log = LoggerFactory.getLogger(WhatsappNotificationService.class);

    private final NotificationRepository notificationRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final WhatsappNotificationRepository whatsappNotificationRepository;
    private final WhatsappTemplateRepository whatsappTemplateRepository;
    private final TemplateRenderEngine renderEngine;

    public WhatsappNotificationService(
            NotificationRepository notificationRepository,
            NotificationRecipientRepository recipientRepository,
            NotificationDeliveryRepository deliveryRepository,
            WhatsappNotificationRepository whatsappNotificationRepository,
            WhatsappTemplateRepository whatsappTemplateRepository,
            TemplateRenderEngine renderEngine) {
        this.notificationRepository = notificationRepository;
        this.recipientRepository = recipientRepository;
        this.deliveryRepository = deliveryRepository;
        this.whatsappNotificationRepository = whatsappNotificationRepository;
        this.whatsappTemplateRepository = whatsappTemplateRepository;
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
            log.info("Skipping WHATSAPP notification for event={} (no customer phone number present)",
                    eventDelivery.getEventType());
            return;
        }

        WhatsappTemplate template = whatsappTemplateRepository.findById(notificationTemplate.getId()).orElseThrow(
                () -> new MaithilException(MaithilConstants.FAILED_STATUS,
                        "WhatsApp template not found: " + notificationTemplate.getId()));

        String rawBody = template.getBodyTemplate();
        String renderedBody = rawBody != null
                ? renderEngine.render(rawBody, payload)
                : template.getProviderTemplateName();

        UUID notificationId = UUID.randomUUID();

        Notification notification = new Notification();
        notification.setNotificationId(notificationId);
        notification.setEventId(eventDelivery.getEventId());
        notification.setChannel(MaithilConstants.WHATSAPP);
        notification.setNotificationStatus(MaithilConstants.PENDING_STATUS);
        notification.setPriority(MaithilConstants.NORMAL);
        notificationRepository.save(notification);

        WhatsappNotification waNotification = new WhatsappNotification();
        waNotification.setNotificationId(notificationId);
        waNotification.setProviderTemplateName(template.getProviderTemplateName());
        waNotification.setLanguageCode(template.getLanguageCode());
        waNotification.setRenderedBody(renderedBody);
        whatsappNotificationRepository.save(waNotification);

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
