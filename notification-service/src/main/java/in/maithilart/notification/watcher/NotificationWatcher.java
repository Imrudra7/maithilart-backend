package in.maithilart.notification.watcher;

import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.context.provider.MicroserviceNameProvider;
import in.maithilart.common.dto.DeliveryRecord;
import in.maithilart.common.event.poller.MaithilEventPoller;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.service.EmailNotificationService;
import in.maithilart.notification.service.NotificationPayloadEnricher;
import in.maithilart.notification.service.NotificationSubscriptionService;
import in.maithilart.notification.service.PushNotificationService;
import in.maithilart.notification.service.SmsNotificationService;
import in.maithilart.notification.service.TemplateResolverService;
import in.maithilart.notification.service.WhatsappNotificationService;

@Service
public class NotificationWatcher {

    private static final Logger log = LoggerFactory.getLogger(NotificationWatcher.class);

    private final MaithilEventPoller eventPoller;
    private final MicroserviceNameProvider microserviceNameProvider;
    private final TemplateResolverService templateResolverService;
    private final NotificationPayloadEnricher payloadEnricher;
    private final EmailNotificationService emailNotificationService;
    private final WhatsappNotificationService whatsappNotificationService;
    private final SmsNotificationService smsNotificationService;
    private final PushNotificationService pushNotificationService;
    private final NotificationSubscriptionService subscriptionService;

    public NotificationWatcher(
            MaithilEventPoller eventPoller,
            MicroserviceNameProvider microserviceNameProvider,
            TemplateResolverService templateResolverService,
            NotificationPayloadEnricher payloadEnricher,
            EmailNotificationService emailNotificationService,
            WhatsappNotificationService whatsappNotificationService,
            SmsNotificationService smsNotificationService,
            PushNotificationService pushNotificationService,
            NotificationSubscriptionService subscriptionService) {
        this.eventPoller = eventPoller;
        this.microserviceNameProvider = microserviceNameProvider;
        this.templateResolverService = templateResolverService;
        this.payloadEnricher = payloadEnricher;
        this.emailNotificationService = emailNotificationService;
        this.whatsappNotificationService = whatsappNotificationService;
        this.smsNotificationService = smsNotificationService;
        this.pushNotificationService = pushNotificationService;
        this.subscriptionService = subscriptionService;
    }

    @Scheduled(fixedDelay = 5000)
    public void poll() {
        List<DeliveryRecord> deliveries = eventPoller
                .pollPendingDeliveries(microserviceNameProvider.getMicroservicename(), 50);

        if (deliveries == null || deliveries.isEmpty()) {
            return;
        }

        log.info("Processing {} pending event deliveries for notification-service", deliveries.size());
        for (DeliveryRecord delivery : deliveries) {
            try {
                process(delivery);
                eventPoller.markSuccess(delivery.getDeliveryId());
            } catch (Exception ex) {
                log.error("Failed processing deliveryId={} eventType={}: {}",
                        delivery.getDeliveryId(), delivery.getEventType(), ex.getMessage(), ex);
                eventPoller.markFailed(delivery, ex.getMessage(), ex);
            }
        }
    }

    private void process(DeliveryRecord delivery) throws Exception {
        Map<String, Object> enrichedPayload = payloadEnricher.enrich(delivery);
        List<NotificationTemplate> templates =
                templateResolverService.resolveTemplates(delivery.getEventType(), enrichedPayload);

        if (templates == null || templates.isEmpty()) {
            log.warn("No active notification templates configured for eventType={}", delivery.getEventType());
            return;
        }

        for (NotificationTemplate template : templates) {
            if (!subscriptionService.isChannelAllowedForEvent(
                    delivery.getEventType(), template.getChannel(), enrichedPayload)) {
                log.debug("Skipping opted-out channel={} eventType={}",
                        template.getChannel(), delivery.getEventType());
                continue;
            }
            switch (template.getChannel()) {
                case MaithilConstants.EMAIL ->
                        emailNotificationService.create(delivery, template, enrichedPayload);
                case MaithilConstants.WHATSAPP ->
                        whatsappNotificationService.create(delivery, template, enrichedPayload);
                case MaithilConstants.SMS ->
                        smsNotificationService.create(delivery, template, enrichedPayload);
                case MaithilConstants.PUSH ->
                        pushNotificationService.create(delivery, template, enrichedPayload);
                default -> log.warn("Ignoring unknown notification channel={} on templateId={}",
                        template.getChannel(), template.getId());
            }
        }
    }
}
