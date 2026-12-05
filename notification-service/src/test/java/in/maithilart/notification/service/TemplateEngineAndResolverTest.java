package in.maithilart.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.notification.entity.NotificationSubscriptionPreference;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.NotificationRepository;
import in.maithilart.notification.repository.NotificationSubscriptionPreferenceRepository;
import in.maithilart.notification.repository.channel.EmailNotificationRepository;
import in.maithilart.notification.repository.channel.PushNotificationRepository;
import in.maithilart.notification.repository.channel.SmsNotificationRepository;
import in.maithilart.notification.repository.channel.WhatsappNotificationRepository;
import in.maithilart.notification.repository.template.NotificationTemplateRepository;
import in.maithilart.notification.util.NotificationEventBridge;

class TemplateEngineAndResolverTest {

    private final TemplateRenderEngine renderEngine = new TemplateRenderEngine();

    @Test
    void rendersFlatNestedAndFallbackTokensCleanly() {
        String template = "Namaste {{fullName|Collector}}, order #{{shortOrderId}} delivering to {{address.city|your city}}. Extra={{missingField}}";
        Map<String, Object> context = Map.of(
                "shortOrderId", "MA1024",
                "address", Map.of("city", "Darbhanga"));

        String rendered = renderEngine.render(template, context);
        assertEquals("Namaste Collector, order #MA1024 delivering to Darbhanga. Extra=", rendered);
    }

    @Test
    void stripsLiteralNullStringsAndUsesFallback() {
        String template = "Hi {{firstName|Patron}}, reason: {{reason|Not specified}}";
        Map<String, Object> context = new java.util.HashMap<>();
        context.put("firstName", "null");
        context.put("reason", null);

        String rendered = renderEngine.render(template, context);
        assertEquals("Hi Patron, reason: Not specified", rendered);
    }

    @Test
    void resolvesIndianPhoneToE164AndFindsEmail() {
        Map<String, Object> payload = Map.of(
                "customer", Map.of("email", "collector@maithilhaat.in"),
                "address", Map.of("phone", "9876543210"));

        assertEquals("collector@maithilhaat.in", renderEngine.resolveRecipientEmail(payload));
        assertEquals("+919876543210", renderEngine.resolveRecipientPhone(payload));
        assertNull(renderEngine.resolveRecipientPhone(Map.of("phone", "12345")));
    }

    @Test
    void resolvesOrderStatusUpdatedToSpecificLifecycleTemplateWithFallback() {
        NotificationTemplateRepository repo = mock(NotificationTemplateRepository.class);
        TemplateResolverService resolver = new TemplateResolverService(repo);

        NotificationTemplate shippedTemplate = new NotificationTemplate();
        shippedTemplate.setTemplateKey(MaithilConstants.ORDER_SHIPPED_EVENT);
        shippedTemplate.setChannel(MaithilConstants.WHATSAPP);
        shippedTemplate.setActive(true);

        when(repo.findByTemplateKeyAndActive(MaithilConstants.ORDER_SHIPPED_EVENT, true))
                .thenReturn(List.of(shippedTemplate));

        List<NotificationTemplate> resolved = resolver.resolveTemplates(
                MaithilConstants.ORDER_STATUS_UPDATED_EVENT,
                Map.of("orderStatus", "SHIPPED"));

        assertEquals(1, resolved.size());
        assertEquals(MaithilConstants.ORDER_SHIPPED_EVENT, resolved.get(0).getTemplateKey());
        verify(repo).findByTemplateKeyAndActive(MaithilConstants.ORDER_SHIPPED_EVENT, true);

        NotificationTemplate genericTemplate = new NotificationTemplate();
        genericTemplate.setTemplateKey(MaithilConstants.ORDER_STATUS_UPDATED_EVENT);
        when(repo.findByTemplateKeyAndActive(MaithilConstants.ORDER_PACKED_EVENT, true))
                .thenReturn(List.of());
        when(repo.findByTemplateKeyAndActive(MaithilConstants.ORDER_STATUS_UPDATED_EVENT, true))
                .thenReturn(List.of(genericTemplate));

        List<NotificationTemplate> fallback = resolver.resolveTemplates(
                MaithilConstants.ORDER_STATUS_UPDATED_EVENT,
                Map.of("status", "PACKED", "id", UUID.randomUUID().toString()));

        assertEquals(1, fallback.size());
        assertEquals(MaithilConstants.ORDER_STATUS_UPDATED_EVENT, fallback.get(0).getTemplateKey());

        NotificationTemplate outForDelivery = new NotificationTemplate();
        outForDelivery.setTemplateKey(MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT);
        when(repo.findByTemplateKeyAndActive(MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT, true))
                .thenReturn(List.of(outForDelivery));

        List<NotificationTemplate> ofd = resolver.resolveTemplates(
                MaithilConstants.ORDER_STATUS_UPDATED_EVENT,
                Map.of("status", "OUT_FOR_DELIVERY"));
        assertEquals(1, ofd.size());
        assertEquals(MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT, ofd.get(0).getTemplateKey());

        List<NotificationTemplate> suppressedOrderCreated = resolver.resolveTemplates(
                MaithilConstants.ORDER_CREATED_EVENT,
                Map.of("status", MaithilConstants.ORDER_PAYMENT_PENDING));
        assertEquals(0, suppressedOrderCreated.size());
    }

    @Test
    void subscriptionPreferencesHonorChannelAndTopicOptOuts() {
        NotificationSubscriptionPreferenceRepository prefRepo = mock(NotificationSubscriptionPreferenceRepository.class);
        NotificationSubscriptionService svc = new NotificationSubscriptionService(
                prefRepo,
                mock(NotificationRecipientRepository.class),
                mock(NotificationRepository.class),
                mock(EmailNotificationRepository.class),
                mock(WhatsappNotificationRepository.class),
                mock(SmsNotificationRepository.class),
                mock(PushNotificationRepository.class),
                mock(NotificationEventBridge.class));

        UUID userId = UUID.randomUUID();
        NotificationSubscriptionPreference pref = new NotificationSubscriptionPreference();
        pref.setUserId(userId);
        pref.setEmailEnabled(true);
        pref.setSmsEnabled(false);
        pref.setCartReminders(false);
        pref.setOrderUpdates(true);

        when(prefRepo.findByUserId(userId)).thenReturn(Optional.of(pref));

        Map<String, Object> payload = Map.of("userId", userId.toString());
        assertEquals(true, svc.isChannelAllowedForEvent(MaithilConstants.ORDER_SHIPPED_EVENT, MaithilConstants.EMAIL, payload));
        assertEquals(false, svc.isChannelAllowedForEvent(MaithilConstants.ORDER_SHIPPED_EVENT, MaithilConstants.SMS, payload));
        assertEquals(false, svc.isChannelAllowedForEvent(MaithilConstants.CART_ABANDONED_EVENT, MaithilConstants.EMAIL, payload));
        assertEquals(true, svc.isChannelAllowedForEvent(MaithilConstants.INVENTORY_LOW_STOCK_EVENT, MaithilConstants.EMAIL, Map.of()));
    }
}
