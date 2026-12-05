package in.maithilart.notification.service;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.repository.template.NotificationTemplateRepository;

@Service
public class TemplateResolverService {

    private final NotificationTemplateRepository notificationTemplateRepository;

    public TemplateResolverService(NotificationTemplateRepository notificationTemplateRepository) {
        this.notificationTemplateRepository = notificationTemplateRepository;
    }

    public List<NotificationTemplate> resolveTemplates(String eventType) {
        if (MaithilConstants.ORDER_CREATED_EVENT.equals(eventType)) {
            return Collections.emptyList();
        }
        return notificationTemplateRepository.findByTemplateKeyAndActive(eventType, true);
    }

    /**
     * Resolves specific lifecycle templates when an event represents a state
     * transition (for example ORDER_STATUS_UPDATED with status=SHIPPED -> ORDER_SHIPPED),
     * falling back cleanly to the base eventType templates if none exist.
     */
    public List<NotificationTemplate> resolveTemplates(String eventType, Map<String, Object> enrichedPayload) {
        if (MaithilConstants.ORDER_CREATED_EVENT.equals(eventType)) {
            return Collections.emptyList();
        }
        if (MaithilConstants.ORDER_STATUS_UPDATED_EVENT.equals(eventType) && enrichedPayload != null) {
            Object rawStatus = enrichedPayload.getOrDefault("orderStatus", enrichedPayload.get("status"));
            if (rawStatus != null) {
                String statusKey = mapOrderStatusToTemplateKey(String.valueOf(rawStatus));
                if (statusKey != null) {
                    List<NotificationTemplate> specific = notificationTemplateRepository
                            .findByTemplateKeyAndActive(statusKey, true);
                    if (!specific.isEmpty()) {
                        return specific;
                    }
                }
            }
        }
        return notificationTemplateRepository.findByTemplateKeyAndActive(eventType, true);
    }

    private String mapOrderStatusToTemplateKey(String status) {
        return switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "CONFIRMED", "ORDER_CONFIRMED" -> MaithilConstants.ORDER_CONFIRMED_EVENT;
            case "PROCESSING", "ORDER_PROCESSING" -> MaithilConstants.ORDER_PROCESSING_EVENT;
            case "PACKED", "ORDER_PACKED" -> MaithilConstants.ORDER_PACKED_EVENT;
            case "SHIPPED", "ORDER_SHIPPED" -> MaithilConstants.ORDER_SHIPPED_EVENT;
            case "OUT_FOR_DELIVERY", "ORDER_OUT_FOR_DELIVERY" -> MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT;
            case "DELIVERED", "ORDER_DELIVERED" -> MaithilConstants.ORDER_DELIVERED_EVENT;
            case "CANCELLED", "ORDER_CANCELLED" -> MaithilConstants.ORDER_CANCELLED_EVENT;
            default -> null;
        };
    }
}
