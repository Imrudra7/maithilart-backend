package in.maithilart.notification.dto;

public class NotificationPreferenceUpdateRequest {

    private String phoneNumber;
    private String deviceToken;
    private Boolean emailEnabled;
    private Boolean whatsappEnabled;
    private Boolean smsEnabled;
    private Boolean pushEnabled;
    private Boolean orderUpdates;
    private Boolean cartReminders;
    private Boolean catalogUpdates;
    private Boolean promotions;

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
}
