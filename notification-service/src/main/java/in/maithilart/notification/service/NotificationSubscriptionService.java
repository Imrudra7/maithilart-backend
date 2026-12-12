package in.maithilart.notification.service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

import in.maithilart.common.cache.MaithilCacheManager;
import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.common.exception.MaithilException;
import in.maithilart.notification.dto.NewsletterSubscribeRequest;
import in.maithilart.notification.dto.NotificationAdminResponse;
import in.maithilart.notification.dto.NotificationPreferenceResponse;
import in.maithilart.notification.dto.NotificationPreferenceUpdateRequest;
import in.maithilart.notification.entity.Notification;
import in.maithilart.notification.entity.NotificationRecipient;
import in.maithilart.notification.entity.NotificationSubscriptionPreference;
import in.maithilart.notification.repository.NotificationRecipientRepository;
import in.maithilart.notification.repository.NotificationRepository;
import in.maithilart.notification.repository.NotificationSubscriptionPreferenceRepository;
import in.maithilart.notification.repository.channel.EmailNotificationRepository;
import in.maithilart.notification.repository.channel.PushNotificationRepository;
import in.maithilart.notification.repository.channel.SmsNotificationRepository;
import in.maithilart.notification.repository.channel.WhatsappNotificationRepository;
import in.maithilart.notification.util.NotificationEventBridge;

@Service
public class NotificationSubscriptionService {

    private static final Logger log = LoggerFactory.getLogger(NotificationSubscriptionService.class);
    private static final Duration PREF_CACHE_TTL = Duration.ofMinutes(5);
    private static final String PREF_USER_KEY_PREFIX = "notif:pref:user:";

    @PersistenceContext
    private EntityManager entityManager;

    private static final Set<String> ADMIN_ONLY_EVENTS = Set.of(
            MaithilConstants.PRODUCT_CREATED,
            MaithilConstants.PRODUCT_UPDATED,
            MaithilConstants.PRODUCT_DELETED,
            MaithilConstants.INVENTORY_LOW_STOCK_EVENT,
            MaithilConstants.PRODUCT_REVIEW_SUBMITTED);

    private static final Set<String> ORDER_STATUS_TOPIC_EVENTS = Set.of(
            MaithilConstants.ORDER_STATUS_UPDATED_EVENT,
            MaithilConstants.ORDER_CONFIRMED_EVENT,
            MaithilConstants.ORDER_PROCESSING_EVENT,
            MaithilConstants.ORDER_PACKED_EVENT,
            MaithilConstants.ORDER_SHIPPED_EVENT,
            MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT,
            MaithilConstants.ORDER_DELIVERED_EVENT,
            MaithilConstants.ORDER_ADDRESS_UPDATED_EVENT);

    private final NotificationSubscriptionPreferenceRepository prefRepository;
    private final NotificationRecipientRepository recipientRepository;
    private final NotificationRepository notificationRepository;
    private final EmailNotificationRepository emailNotificationRepository;
    private final WhatsappNotificationRepository whatsappNotificationRepository;
    private final SmsNotificationRepository smsNotificationRepository;
    private final PushNotificationRepository pushNotificationRepository;
    private final NotificationEventBridge notificationEventBridge;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MaithilCacheManager cacheManager;

    public NotificationSubscriptionService(
            NotificationSubscriptionPreferenceRepository prefRepository,
            NotificationRecipientRepository recipientRepository,
            NotificationRepository notificationRepository,
            EmailNotificationRepository emailNotificationRepository,
            WhatsappNotificationRepository whatsappNotificationRepository,
            SmsNotificationRepository smsNotificationRepository,
            PushNotificationRepository pushNotificationRepository,
            NotificationEventBridge notificationEventBridge) {
        this.prefRepository = prefRepository;
        this.recipientRepository = recipientRepository;
        this.notificationRepository = notificationRepository;
        this.emailNotificationRepository = emailNotificationRepository;
        this.whatsappNotificationRepository = whatsappNotificationRepository;
        this.smsNotificationRepository = smsNotificationRepository;
        this.pushNotificationRepository = pushNotificationRepository;
        this.notificationEventBridge = notificationEventBridge;
    }

    private void acquireUserPreferenceLock(UUID userId) {
        if (entityManager == null || userId == null) {
            return;
        }
        try {
            entityManager.createNativeQuery("SELECT pg_advisory_xact_lock(hashtext(:lockKey))")
                    .setParameter("lockKey", "notif-pref:" + userId)
                    .getSingleResult();
        } catch (Exception ex) {
            log.debug("Advisory notification preference lock skipped: {}", ex.getMessage());
        }
    }

    @Transactional
    public NotificationPreferenceResponse getOrCreateForUser(UUID userId, String email) {
        if (userId != null && cacheManager != null) {
            NotificationPreferenceResponse cached = cacheManager.get(
                    PREF_USER_KEY_PREFIX + userId, NotificationPreferenceResponse.class);
            if (cached != null) {
                return cached;
            }
        }
        Optional<NotificationSubscriptionPreference> fastExisting = prefRepository.findByUserId(userId);
        if (fastExisting.isPresent()) {
            NotificationPreferenceResponse res = toResponse(fastExisting.get());
            if (userId != null && cacheManager != null) {
                cacheManager.put(PREF_USER_KEY_PREFIX + userId, res, PREF_CACHE_TTL);
            }
            return res;
        }
        acquireUserPreferenceLock(userId);
        NotificationSubscriptionPreference pref = findOrCreateUserEntity(userId, email);
        NotificationPreferenceResponse res = toResponse(pref);
        if (userId != null && cacheManager != null) {
            cacheManager.put(PREF_USER_KEY_PREFIX + userId, res, PREF_CACHE_TTL);
        }
        return res;
    }

    @Transactional
    public NotificationPreferenceResponse updateForUser(
            UUID userId, String email, NotificationPreferenceUpdateRequest request) {
        acquireUserPreferenceLock(userId);
        NotificationSubscriptionPreference pref = findOrCreateUserEntity(userId, email);
        if (request != null) {
            if (request.getPhoneNumber() != null) {
                pref.setPhoneNumber(request.getPhoneNumber().trim());
            }
            if (request.getDeviceToken() != null) {
                pref.setDeviceToken(request.getDeviceToken().trim());
            }
            if (request.getEmailEnabled() != null) {
                pref.setEmailEnabled(request.getEmailEnabled());
            }
            if (request.getWhatsappEnabled() != null) {
                pref.setWhatsappEnabled(request.getWhatsappEnabled());
            }
            if (request.getSmsEnabled() != null) {
                pref.setSmsEnabled(request.getSmsEnabled());
            }
            if (request.getPushEnabled() != null) {
                pref.setPushEnabled(request.getPushEnabled());
            }
            if (request.getOrderUpdates() != null) {
                pref.setOrderUpdates(request.getOrderUpdates());
            }
            if (request.getCartReminders() != null) {
                pref.setCartReminders(request.getCartReminders());
            }
            if (request.getCatalogUpdates() != null) {
                pref.setCatalogUpdates(request.getCatalogUpdates());
            }
            if (request.getPromotions() != null) {
                pref.setPromotions(request.getPromotions());
            }
        }
        NotificationPreferenceResponse updated = toResponse(prefRepository.save(pref));
        if (userId != null && cacheManager != null) {
            cacheManager.put(PREF_USER_KEY_PREFIX + userId, updated, PREF_CACHE_TTL);
        }
        return updated;
    }

    @Transactional
    public NotificationPreferenceResponse subscribeNewsletter(NewsletterSubscribeRequest request) {
        String normalizedEmail = request.getEmail().trim().toLowerCase(Locale.ROOT);
        NotificationSubscriptionPreference pref = prefRepository.findByEmailIgnoreCase(normalizedEmail)
                .orElseGet(() -> {
                    NotificationSubscriptionPreference created = new NotificationSubscriptionPreference();
                    created.setPreferenceId(UUID.randomUUID());
                    created.setUnsubscribeToken(UUID.randomUUID().toString());
                    created.setEmail(normalizedEmail);
                    return created;
                });

        pref.setEmail(normalizedEmail);
        pref.setEmailEnabled(Boolean.TRUE);
        pref.setCatalogUpdates(Boolean.TRUE);
        pref.setPromotions(Boolean.TRUE);
        if (StringUtils.hasText(request.getPhoneNumber())) {
            pref.setPhoneNumber(request.getPhoneNumber().trim());
        }
        NotificationSubscriptionPreference saved = prefRepository.save(pref);
        if (saved.getUserId() != null && cacheManager != null) {
            cacheManager.delete(PREF_USER_KEY_PREFIX + saved.getUserId());
        }
        notificationEventBridge.publishNewsletterSubscribed(saved, request.getFullName());
        return toResponse(saved);
    }

    @Transactional
    public NotificationPreferenceResponse unsubscribeByToken(String token, String channel, String topic) {
        if (!StringUtils.hasText(token)) {
            throw new MaithilException(MaithilConstants.INVALID_REQUEST, "Unsubscribe token is required");
        }
        NotificationSubscriptionPreference pref = prefRepository.findByUnsubscribeToken(token.trim())
                .orElseThrow(() -> new MaithilException(MaithilConstants.DATA_NOT_FOUND, "Invalid unsubscribe token"));

        boolean updatedSpecific = false;
        if (StringUtils.hasText(channel)) {
            updatedSpecific = true;
            switch (channel.trim().toUpperCase(Locale.ROOT)) {
                case MaithilConstants.EMAIL -> pref.setEmailEnabled(Boolean.FALSE);
                case MaithilConstants.WHATSAPP -> pref.setWhatsappEnabled(Boolean.FALSE);
                case MaithilConstants.SMS -> pref.setSmsEnabled(Boolean.FALSE);
                case MaithilConstants.PUSH -> pref.setPushEnabled(Boolean.FALSE);
                case "ALL" -> {
                    pref.setWhatsappEnabled(Boolean.FALSE);
                    pref.setSmsEnabled(Boolean.FALSE);
                    pref.setPushEnabled(Boolean.FALSE);
                    pref.setCatalogUpdates(Boolean.FALSE);
                    pref.setPromotions(Boolean.FALSE);
                    pref.setCartReminders(Boolean.FALSE);
                }
                default -> throw new MaithilException(MaithilConstants.INVALID_REQUEST,
                        "Unsupported unsubscribe channel: " + channel);
            }
        }
        if (StringUtils.hasText(topic)) {
            updatedSpecific = true;
            switch (topic.trim().toUpperCase(Locale.ROOT)) {
                case "CATALOG", "CATALOG_UPDATES", "NEWSLETTER" -> pref.setCatalogUpdates(Boolean.FALSE);
                case "PROMOTIONS", "MARKETING" -> pref.setPromotions(Boolean.FALSE);
                case "CART", "CART_REMINDERS" -> pref.setCartReminders(Boolean.FALSE);
                case "ORDER", "ORDER_UPDATES" -> pref.setOrderUpdates(Boolean.FALSE);
                default -> throw new MaithilException(MaithilConstants.INVALID_REQUEST,
                        "Unsupported unsubscribe topic: " + topic);
            }
        }
        if (!updatedSpecific) {
            pref.setCatalogUpdates(Boolean.FALSE);
            pref.setPromotions(Boolean.FALSE);
            pref.setCartReminders(Boolean.FALSE);
        }
        NotificationSubscriptionPreference saved = prefRepository.save(pref);
        if (saved.getUserId() != null && cacheManager != null) {
            cacheManager.delete(PREF_USER_KEY_PREFIX + saved.getUserId());
        }
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public boolean isChannelAllowedForEvent(String eventType, String channel, Map<String, Object> payload) {
        if (ADMIN_ONLY_EVENTS.contains(eventType)) {
            return true;
        }
        Optional<NotificationSubscriptionPreference> prefOpt = findForPayload(payload);
        if (prefOpt.isEmpty()) {
            return true;
        }
        NotificationSubscriptionPreference pref = prefOpt.get();
        if (channel != null) {
            boolean channelAllowed = switch (channel.trim().toUpperCase(Locale.ROOT)) {
                case MaithilConstants.EMAIL -> !Boolean.FALSE.equals(pref.getEmailEnabled());
                case MaithilConstants.WHATSAPP -> !Boolean.FALSE.equals(pref.getWhatsappEnabled());
                case MaithilConstants.SMS -> !Boolean.FALSE.equals(pref.getSmsEnabled());
                case MaithilConstants.PUSH -> !Boolean.FALSE.equals(pref.getPushEnabled());
                default -> true;
            };
            if (!channelAllowed) {
                return false;
            }
        }

        if (MaithilConstants.CART_ABANDONED_EVENT.equals(eventType)) {
            return !Boolean.FALSE.equals(pref.getCartReminders());
        }
        if (ORDER_STATUS_TOPIC_EVENTS.contains(eventType)) {
            return !Boolean.FALSE.equals(pref.getOrderUpdates());
        }
        return true;
    }

    @Transactional(readOnly = true)
    public Optional<NotificationSubscriptionPreference> findForPayload(Map<String, Object> payload) {
        if (payload == null) {
            return Optional.empty();
        }
        Object rawUserId = payload.get("userId");
        if (rawUserId != null) {
            try {
                Optional<NotificationSubscriptionPreference> byUser =
                        prefRepository.findByUserId(UUID.fromString(String.valueOf(rawUserId).trim()));
                if (byUser.isPresent()) {
                    return byUser;
                }
            } catch (IllegalArgumentException ignored) {
                // fall back to email lookup
            }
        }
        Object rawEmail = payload.get("email");
        if (rawEmail != null && !String.valueOf(rawEmail).isBlank()) {
            return prefRepository.findByEmailIgnoreCase(String.valueOf(rawEmail).trim());
        }
        return Optional.empty();
    }

    @Transactional(readOnly = true)
    public Page<NotificationAdminResponse> getMyNotifications(UUID userId, String email, int page, int size) {
        Set<String> targets = new LinkedHashSet<>();
        if (StringUtils.hasText(email)) {
            targets.add(email.trim());
            targets.add(email.trim().toLowerCase(Locale.ROOT));
        }
        if (userId != null) {
            targets.add(userId.toString());
            prefRepository.findByUserId(userId).ifPresent(pref -> {
                if (StringUtils.hasText(pref.getPhoneNumber())) {
                    targets.add(pref.getPhoneNumber().trim());
                }
                if (StringUtils.hasText(pref.getDeviceToken())) {
                    targets.add(pref.getDeviceToken().trim());
                }
            });
        }
        if (targets.isEmpty()) {
            return Page.empty();
        }

        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), 50);
        Page<NotificationRecipient> recipientPage = recipientRepository.findByRecipientInOrderByCreatedAtDesc(
                targets, PageRequest.of(safePage, safeSize));

        List<NotificationAdminResponse> items = new ArrayList<>();
        for (NotificationRecipient recipient : recipientPage.getContent()) {
            notificationRepository.findById(recipient.getNotificationId())
                    .ifPresent(n -> items.add(toUserNotificationItem(n)));
        }
        return new PageImpl<>(items, recipientPage.getPageable(), recipientPage.getTotalElements());
    }

    private NotificationAdminResponse toUserNotificationItem(Notification n) {
        NotificationAdminResponse item = new NotificationAdminResponse();
        item.setNotificationId(n.getNotificationId());
        item.setEventId(n.getEventId());
        item.setChannel(n.getChannel());
        item.setNotificationStatus(n.getNotificationStatus());
        item.setSentAt(n.getSentAt());
        item.setCreatedAt(n.getCreatedAt());

        String ch = n.getChannel();
        if (MaithilConstants.EMAIL.equals(ch)) {
            emailNotificationRepository.findById(n.getNotificationId()).ifPresent(e -> {
                item.setSubject(e.getSubject());
                item.setTextBody(e.getTextBody());
            });
        } else if (MaithilConstants.WHATSAPP.equals(ch)) {
            whatsappNotificationRepository.findById(n.getNotificationId()).ifPresent(w -> {
                item.setSubject(w.getProviderTemplateName());
                item.setTextBody(w.getRenderedBody());
            });
        } else if (MaithilConstants.SMS.equals(ch)) {
            smsNotificationRepository.findById(n.getNotificationId()).ifPresent(s -> {
                item.setSubject("SMS Alert");
                item.setTextBody(s.getMessage());
            });
        } else if (MaithilConstants.PUSH.equals(ch)) {
            pushNotificationRepository.findById(n.getNotificationId()).ifPresent(p -> {
                item.setSubject(p.getTitle());
                item.setTextBody(p.getBody());
            });
        }
        return item;
    }

    private NotificationSubscriptionPreference findOrCreateUserEntity(UUID userId, String email) {
        Optional<NotificationSubscriptionPreference> existing = prefRepository.findByUserId(userId);
        if (existing.isPresent()) {
            return existing.get();
        }
        if (StringUtils.hasText(email)) {
            Optional<NotificationSubscriptionPreference> byEmail =
                    prefRepository.findByEmailIgnoreCase(email.trim());
            if (byEmail.isPresent()) {
                NotificationSubscriptionPreference pref = byEmail.get();
                pref.setUserId(userId);
                return prefRepository.save(pref);
            }
        }
        NotificationSubscriptionPreference created = new NotificationSubscriptionPreference();
        created.setPreferenceId(UUID.randomUUID());
        created.setUserId(userId);
        created.setEmail(StringUtils.hasText(email) ? email.trim().toLowerCase(Locale.ROOT) : null);
        created.setUnsubscribeToken(UUID.randomUUID().toString());
        return prefRepository.save(created);
    }

    private NotificationPreferenceResponse toResponse(NotificationSubscriptionPreference pref) {
        NotificationPreferenceResponse res = new NotificationPreferenceResponse();
        res.setPreferenceId(pref.getPreferenceId());
        res.setUserId(pref.getUserId());
        res.setEmail(pref.getEmail());
        res.setPhoneNumber(pref.getPhoneNumber());
        res.setDeviceToken(pref.getDeviceToken());
        res.setEmailEnabled(Boolean.TRUE.equals(pref.getEmailEnabled()));
        res.setWhatsappEnabled(Boolean.TRUE.equals(pref.getWhatsappEnabled()));
        res.setSmsEnabled(Boolean.TRUE.equals(pref.getSmsEnabled()));
        res.setPushEnabled(Boolean.TRUE.equals(pref.getPushEnabled()));
        res.setOrderUpdates(Boolean.TRUE.equals(pref.getOrderUpdates()));
        res.setCartReminders(Boolean.TRUE.equals(pref.getCartReminders()));
        res.setCatalogUpdates(Boolean.TRUE.equals(pref.getCatalogUpdates()));
        res.setPromotions(Boolean.TRUE.equals(pref.getPromotions()));
        res.setUnsubscribeToken(pref.getUnsubscribeToken());
        res.setUpdatedAt(pref.getUpdatedAt());
        return res;
    }
}
