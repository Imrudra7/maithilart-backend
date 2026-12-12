package in.maithilart.order.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class OrderResponse {

    private UUID orderId;

    private UUID userId;

    private String status;

    private String paymentStatus;

    private OrderAddressResponse address;

    private List<OrderItemResponse> items;

    private BigDecimal itemTotalAmount;

    private BigDecimal discountedItemTotalAmount;

    private BigDecimal handlingFee;

    private BigDecimal deliveryPartnerFee;

    private BigDecimal platformFee;

    private BigDecimal toPay;

    private String couponCode;

    private BigDecimal couponDiscount;

    private Instant createdAt;
    
    private Instant updatedAt;

    public UUID getOrderId() {
        return orderId;
    }

    public void setOrderId(UUID orderId) {
        this.orderId = orderId;
    }

    public UUID getUserId() {
        return userId;
    }

    public void setUserId(UUID userId) {
        this.userId = userId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getPaymentStatus() {
        return paymentStatus;
    }

    public void setPaymentStatus(String paymentStatus) {
        this.paymentStatus = paymentStatus;
    }

    public OrderAddressResponse getAddress() {
        return address;
    }

    public void setAddress(OrderAddressResponse address) {
        this.address = address;
    }

    public List<OrderItemResponse> getItems() {
        return items;
    }

    public void setItems(List<OrderItemResponse> items) {
        this.items = items;
    }

    public BigDecimal getItemTotalAmount() {
        return itemTotalAmount;
    }

    public void setItemTotalAmount(BigDecimal itemTotalAmount) {
        this.itemTotalAmount = itemTotalAmount;
    }

    public BigDecimal getDiscountedItemTotalAmount() {
        return discountedItemTotalAmount;
    }

    public void setDiscountedItemTotalAmount(BigDecimal discountedItemTotalAmount) {
        this.discountedItemTotalAmount = discountedItemTotalAmount;
    }

    public BigDecimal getHandlingFee() {
        return handlingFee;
    }

    public void setHandlingFee(BigDecimal handlingFee) {
        this.handlingFee = handlingFee;
    }

    public BigDecimal getDeliveryPartnerFee() {
        return deliveryPartnerFee;
    }

    public void setDeliveryPartnerFee(BigDecimal deliveryPartnerFee) {
        this.deliveryPartnerFee = deliveryPartnerFee;
    }

    public BigDecimal getPlatformFee() {
        return platformFee;
    }

    public void setPlatformFee(BigDecimal platformFee) {
        this.platformFee = platformFee;
    }

    public BigDecimal getToPay() {
        return toPay;
    }

    public void setToPay(BigDecimal toPay) {
        this.toPay = toPay;
    }

    public String getCouponCode() {
        return couponCode;
    }

    public void setCouponCode(String couponCode) {
        this.couponCode = couponCode;
    }

    public BigDecimal getCouponDiscount() {
        return couponDiscount;
    }

    public void setCouponDiscount(BigDecimal couponDiscount) {
        this.couponDiscount = couponDiscount;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

	public Instant getUpdatedAt() {
		return updatedAt;
	}

	public void setUpdatedAt(Instant updatedAt) {
		this.updatedAt = updatedAt;
	}

	public void setCreatedAt(Instant createdAt) {
		this.createdAt= createdAt;
		
	}

}