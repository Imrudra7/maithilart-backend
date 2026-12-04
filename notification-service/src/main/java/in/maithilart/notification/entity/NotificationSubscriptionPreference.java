package in.maithilart.notification.entity;

import java.time.Instant;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(
        name = "notification_subscription_preference",
        schema = "notification",
        indexes = {
                @Index(name = "idx_notif_pref_email", columnList = "email"),
                @Index(name = "idx_notif_pref_token", columnList = "unsubscribe_token")
        })
public class NotificationSubscriptionPreference {

    @Id
    @Column(name = "preference_id", nullable = false)
    private UUID preferenceId;

    @Column(name = "user_id", unique = true)
    private UUID userId;

    @Column(name = "email", length = 255)
    private String email;

    @Column(name = "phone_number", length = 30)
    private String phoneNumber;

    @Column(name = "device_token", length = 512)
    private String deviceToken;

    @Column(name = "email_enabled", nullable = false)
    private Boolean emailEnabled = Boolean.TRUE;

    @Column(name = "whatsapp_enabled", nullable = false)
    private Boolean whatsappEnabled = Boolean.TRUE;

    @Column(name = "sms_enabled", nullable = false)
    private Boolean smsEnabled = Boolean.TRUE;

    @Column(name = "push_enabled", nullable = false)
    private Boolean pushEnabled = Boolean.TRUE;

    @Column(name = "order_updates", nullable = false)
    private Boolean orderUpdates = Boolean.TRUE;

    @Column(name = "cart_reminders", nullable = false)
    private Boolean cartReminders = Boolean.TRUE;

    @Column(name = "catalog_updates", nullable = false)
    private Boolean catalogUpdates = Boolean.FALSE;

    @Column(name = "promotions", nullable = false)
    private Boolean promotions = Boolean.FALSE;

    @Column(name = "unsubscribe_token", nullable = false, unique = true, length = 64)
    private String unsubscribeToken;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at")
    private Instant updatedAt;

    @PrePersist
    public void ensureDefaults() {
        if (preferenceId == null) {
            preferenceId = UUID.randomUUID();
        }
        if (unsubscribeToken == null || unsubscribeToken.isBlank()) {
            unsubscribeToken = UUID.randomUUID().toString();
        }
        if (emailEnabled == null) emailEnabled = Boolean.TRUE;
        if (whatsappEnabled == null) whatsappEnabled = Boolean.TRUE;
        if (smsEnabled == null) smsEnabled = Boolean.TRUE;
        if (pushEnabled == null) pushEnabled = Boolean.TRUE;
        if (orderUpdates == null) orderUpdates = Boolean.TRUE;
        if (cartReminders == null) cartReminders = Boolean.TRUE;
        if (catalogUpdates == null) catalogUpdates = Boolean.FALSE;
        if (promotions == null) promotions = Boolean.FALSE;
    }

    public UUID getPreferenceId() {
        return preferenceId;
    }

    public void setPreferenceId(UUID preferenceId) {
        this.preferenceId = preferenceId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public String getPhoneNumber() {
        return phoneNumber;
    }

    public void setPhoneNumber(String phoneNumber) {
        this.phoneNumber = phoneNumber;
    }

    public String getDeviceToken() {
        return deviceToken;
    }

    public void setDeviceToken(String deviceToken) {
        this.deviceToken = deviceToken;
    }

    public Boolean getEmailEnabled() {
        return emailEnabled;
    }

    public void setEmailEnabled(Boolean emailEnabled) {
        this.emailEnabled = emailEnabled;
    }

    public Boolean getWhatsappEnabled() {
        return whatsappEnabled;
    }

    public void setWhatsappEnabled(Boolean whatsappEnabled) {
        this.whatsappEnabled = whatsappEnabled;
    }

    public Boolean getSmsEnabled() {
        return smsEnabled;
    }

    public void setSmsEnabled(Boolean smsEnabled) {
        this.smsEnabled = smsEnabled;
    }

    public Boolean getPushEnabled() {
        return pushEnabled;
    }

    public void setPushEnabled(Boolean pushEnabled) {
        this.pushEnabled = pushEnabled;
    }

    public Boolean getOrderUpdates() {
        return orderUpdates;
    }

    public void setOrderUpdates(Boolean orderUpdates) {
        this.orderUpdates = orderUpdates;
    }

    public Boolean getCartReminders() {
        return cartReminders;
    }

    public void setCartReminders(Boolean cartReminders) {
        this.cartReminders = cartReminders;
    }

    public Boolean getCatalogUpdates() {
        return catalogUpdates;
    }

    public void setCatalogUpdates(Boolean catalogUpdates) {
        this.catalogUpdates = catalogUpdates;
    }

    public Boolean getPromotions() {
        return promotions;
    }

    public void setPromotions(Boolean promotions) {
        this.promotions = promotions;
    }

    public String getUnsubscribeToken() {
        return unsubscribeToken;
    }

    public void setUnsubscribeToken(String unsubscribeToken) {
        this.unsubscribeToken = unsubscribeToken;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
