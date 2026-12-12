package in.maithilart.notification.config;

import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import in.maithilart.common.constants.MaithilConstants;
import in.maithilart.notification.entity.template.EmailTemplate;
import in.maithilart.notification.entity.template.NotificationTemplate;
import in.maithilart.notification.entity.template.PushTemplate;
import in.maithilart.notification.entity.template.SmsTemplate;
import in.maithilart.notification.entity.template.WhatsappTemplate;
import in.maithilart.notification.repository.template.EmailTemplateRepository;
import in.maithilart.notification.repository.template.NotificationTemplateRepository;
import in.maithilart.notification.repository.template.PushTemplateRepository;
import in.maithilart.notification.repository.template.SmsTemplateRepository;
import in.maithilart.notification.repository.template.WhatsappTemplateRepository;

/**
 * Seeds a complete, cohesive multi-channel template suite across EMAIL, WHATSAPP,
 * SMS, and PUSH for every core MaithilHaat lifecycle event. Idempotent on startup:
 * creates missing templates cleanly and skips admin-customized higher versions.
 */
@Component
public class NotificationTemplateBootstrap {

    private static final Logger log = LoggerFactory.getLogger(NotificationTemplateBootstrap.class);

    private final NotificationTemplateRepository templateRepo;
    private final EmailTemplateRepository emailRepo;
    private final WhatsappTemplateRepository whatsappRepo;
    private final SmsTemplateRepository smsRepo;
    private final PushTemplateRepository pushRepo;

    public NotificationTemplateBootstrap(
            NotificationTemplateRepository templateRepo,
            EmailTemplateRepository emailRepo,
            WhatsappTemplateRepository whatsappRepo,
            SmsTemplateRepository smsRepo,
            PushTemplateRepository pushRepo) {
        this.templateRepo = templateRepo;
        this.emailRepo = emailRepo;
        this.whatsappRepo = whatsappRepo;
        this.smsRepo = smsRepo;
        this.pushRepo = pushRepo;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public void seedTemplates() {
        log.info("Synchronizing MaithilHaat multi-channel notification templates...");

        seedUserCreated();
        seedUserProfileUpdated();
        seedPasswordResetRequested();
        seedNewsletterSubscribed();
        seedCartAbandoned();
        deactivateTemplates(MaithilConstants.ORDER_CREATED_EVENT);
        seedOrderConfirmed();
        seedOrderProcessing();
        seedPaymentSuccess();
        seedPaymentFailed();
        seedPaymentRefunded();
        seedOrderPacked();
        seedOrderShipped();
        seedOrderOutForDelivery();
        seedOrderDelivered();
        seedOrderCancelled();
        seedOrderAddressUpdated();
        seedOrderStatusUpdated();
        seedProductCreated();
        seedProductUpdated();
        seedProductDeleted();
        seedInventoryLowStock();
        seedProductReviewSubmitted();

        log.info("MaithilHaat notification templates synchronized (active={}).", templateRepo.countByActive(true));
    }

    private void seedUserCreated() {
        String key = MaithilConstants.USER_CREATED;
        String subject = "Welcome to MaithilHaat, {{firstName|Collector}} — Your Mithila Atelier Account Is Ready";
        String extraHighlights =
                "<table role='presentation' width='100%' cellpadding='0' cellspacing='0' style='margin:18px 0 8px 0;border-collapse:collapse;'>"
                + "<tr><td style='padding:10px 14px;background:#faf7f2;border-left:3px solid #7c2d12;border-radius:6px;font-size:13px;color:#3f2e24;line-height:1.6;'>"
                + "<strong style='color:#25140d;'>What awaits you at MaithilHaat:</strong><br/>"
                + "&#10003; Handcrafted Madhubani paintings, Sikki grass art &amp; handloom textiles<br/>"
                + "&#10003; Sourced directly from verified artisan clusters in Darbhanga &amp; Madhubani<br/>"
                + "&#10003; Shock-proof insured transit &amp; live order tracking"
                + "</td></tr></table>";
        String htmlBody = brandEmail(
                "ATELIER MEMBERSHIP",
                "Namaste {{firstName|Collector}}, welcome to MaithilHaat!",
                "Thank you for joining the MaithilHaat Atelier community. Your collector account is now active and ready to explore authentic handcrafted treasures from Bihar.",
                detailBox(
                        "Account Holder", "{{fullName|Collector}}",
                        "Registered Email", "{{email}}",
                        "Origin Hub", "Darbhanga & Madhubani, Bihar"
                ),
                extraHighlights,
                "Explore Atelier Collection",
                "{{shopUrl}}"
        );
        String textBody = "Namaste {{firstName|Collector}}! Welcome to MaithilHaat Atelier. "
                + "Your collector account ({{email}}) is now active. "
                + "Explore authentic handcrafted Madhubani art, Sikki decor, and regional treats at {{shopUrl}}.";

        upsertEmailTemplate(key, subject, htmlBody, textBody);
        ensureWhatsapp(
                key,
                "maithilhaat_welcome_v1",
                "en",
                "Namaste *{{firstName|Collector}}*! Welcome to *MaithilHaat* Atelier. Your account ({{email}}) is now active. Browse handcrafted Madhubani art, Sikki decor & regional treats: {{shopUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Welcome {{firstName|Collector}}! Your collector account is active. Shop authentic Mithila craft: {{shopUrl}}"
        );
        ensurePush(
                key,
                "Welcome to MaithilHaat, {{firstName|Collector}}",
                "Your collector account is ready. Discover handpicked Madhubani paintings & Bihar craft.",
                "{{shopUrl}}"
        );
    }

    private void upsertEmailTemplate(String templateKey, String subject, String htmlBody, String textBody) {
        Optional<NotificationTemplate> existing =
                templateRepo.findFirstByTemplateKeyAndChannelOrderByVersionDesc(templateKey, MaithilConstants.EMAIL);
        if (existing.isEmpty()) {
            ensureEmail(templateKey, subject, htmlBody, textBody);
            return;
        }
        NotificationTemplate meta = existing.get();
        emailRepo.findById(meta.getId()).ifPresent(email -> {
            email.setSubject(subject);
            email.setHtmlBody(htmlBody);
            email.setTextBody(textBody);
            emailRepo.save(email);
            log.info("Upgraded {} email template (id={}) to latest redesigned version.", templateKey, meta.getId());
        });
    }

    private void seedPasswordResetRequested() {
        String key = MaithilConstants.PASSWORD_RESET_REQUESTED;
        ensureEmail(
                key,
                "Reset Your MaithilHaat Password",
                brandEmail(
                        "ACCOUNT SECURITY",
                        "Reset your password, {{firstName|Collector}}",
                        "We received a request to reset the password for your MaithilHaat account ({{email}}). Click the button below to choose a new password. This link is valid for {{expiresInMinutes|30}} minutes and can only be used once.",
                        detailBox(
                                "Account Email", "{{email}}",
                                "Link Validity", "{{expiresInMinutes|30}} minutes",
                                "Security Note", "If you did not request this, you can safely ignore this email."
                        ),
                        "",
                        "Reset Password",
                        "{{resetUrl}}"
                ),
                "Reset your MaithilHaat password using this link (valid for {{expiresInMinutes|30}} minutes): {{resetUrl}} . If you did not request this, please ignore this email."
        );
    }

    private void deactivateTemplates(String templateKey) {
        var active = templateRepo.findByTemplateKeyAndActive(templateKey, Boolean.TRUE);
        if (active == null || active.isEmpty()) {
            return;
        }
        active.forEach(t -> t.setActive(Boolean.FALSE));
        templateRepo.saveAll(active);
        log.info("Deactivated {} {} notification templates so unpaid checkouts stay silent.", active.size(), templateKey);
    }

    private void seedOrderCreated() {
        String key = MaithilConstants.ORDER_CREATED_EVENT;
        ensureEmail(
                key,
                "Order {{shortOrderId}} Received — MaithilHaat",
                brandEmail(
                        "ORDER PLACED",
                        "Thank you, {{firstName|Collector}}",
                        "We have received your order {{shortOrderId}} ({{orderDate}}). Complete payment confirmation if pending, and our studio artisans will begin protective wrapping.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Current Status", "{{statusLabel|Placed}}",
                                "Deliver To", "{{shippingAddress|Your Saved Address}}"
                        ),
                        itemsLedgerBlock(),
                        "Inspect Order {{shortOrderId}}",
                        "{{orderUrl}}"
                ),
                "Order {{shortOrderId}} received on {{orderDate}}. Total: INR {{toPay}}. Items: {{itemsSummary}}. Track: {{orderUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_order_placed_v1",
                "en",
                "Namaste *{{firstName|Collector}}*, your *MaithilHaat* order *{{shortOrderId}}* has been placed!\n\n*Items:* {{itemsSummary}}\n*Total Payable:* ₹{{toPay}}\n*Delivery:* {{city}}, {{postalCode}}\n\nView order: {{orderUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Order {{shortOrderId}} placed for INR {{toPay}} ({{itemsCount|1}} item). Track status: {{orderUrl}}"
        );
        ensurePush(
                key,
                "Order {{shortOrderId}} Placed",
                "Your Mithila craft selection (₹{{toPay}}) is reserved. Tap to inspect details.",
                "/orders/{{orderId}}"
        );
    }

    private void seedPaymentSuccess() {
        String key = MaithilConstants.PAYMENT_SUCCESS;
        ensureEmail(
                key,
                "Payment Confirmed (₹{{amount}}) for Order {{shortOrderId}} — MaithilHaat",
                brandEmail(
                        "PAYMENT RECEIPT",
                        "Payment verified for {{shortOrderId}}",
                        "Thank you, {{firstName|Collector}}. We have verified your payment of ₹{{amount}} ({{currency}}). Your handcrafted order is now queued for museum-grade studio packaging.",
                        detailBox(
                                "Amount Paid", "₹{{amount}} ({{currency}})",
                                "Gateway & Ref", "{{gateway}} · {{gatewayPaymentId}}",
                                "Order Reference", "{{shortOrderId}}"
                        ),
                        itemsLedgerBlock(),
                        "Track Order & Dispatch",
                        "{{orderUrl}}"
                ),
                "Payment of INR {{amount}} confirmed for MaithilHaat Order {{shortOrderId}} (Ref: {{gatewayPaymentId}}). Track here: {{orderUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_payment_receipt_v1",
                "en",
                "*Payment Confirmed* — *MaithilHaat*\n\nNamaste *{{firstName|Collector}}*, we received *₹{{amount}}* via {{gateway}} for order *{{shortOrderId}}*.\n*Ref ID:* {{gatewayPaymentId}}\n*Items:* {{itemsSummary}}\n\nWe will notify you once packed & shipped. Track: {{orderUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Payment of INR {{amount}} confirmed for Order {{shortOrderId}} (Ref {{gatewayPaymentId}}). Track: {{orderUrl}}"
        );
        ensurePush(
                key,
                "Payment Verified — ₹{{amount}}",
                "Order {{shortOrderId}} is confirmed and queued for studio packaging.",
                "/orders/{{orderId}}"
        );
    }

    private void seedPaymentFailed() {
        String key = MaithilConstants.PAYMENT_FAILED;
        ensureEmail(
                key,
                "Action Needed: Payment Incomplete for Order {{shortOrderId}}",
                brandEmail(
                        "PAYMENT INCOMPLETE",
                        "Complete your order {{shortOrderId}}",
                        "Hi {{firstName|Collector}}, your payment attempt for ₹{{amount}} did not complete or timed out. Your handcrafted pieces are still reserved briefly—you can retry securely using UPI or Razorpay.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Pending Amount", "₹{{amount}}",
                                "Status", "Awaiting Payment Retry"
                        ),
                        "",
                        "Retry Payment Now",
                        "{{orderUrl}}"
                ),
                "Payment for MaithilHaat Order {{shortOrderId}} (INR {{amount}}) was not completed. Retry safely at {{orderUrl}}."
        );
        ensureWhatsapp(
                key,
                "maithilhaat_payment_retry_v1",
                "en",
                "Hi *{{firstName|Collector}}*, your payment of *₹{{amount}}* for MaithilHaat order *{{shortOrderId}}* could not be completed. Complete it securely here: {{orderUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Payment incomplete for Order {{shortOrderId}} (INR {{amount}}). Complete securely: {{orderUrl}}"
        );
        ensurePush(
                key,
                "Payment Incomplete for {{shortOrderId}}",
                "Tap to retry payment securely via UPI, card, or COD.",
                "/orders/{{orderId}}"
        );
    }

    private void seedOrderPacked() {
        String key = MaithilConstants.ORDER_PACKED_EVENT;
        ensureEmail(
                key,
                "Order {{shortOrderId}} Packed with Studio Care — MaithilHaat",
                brandEmail(
                        "STUDIO PACKED",
                        "Your pieces are packed & sealed",
                        "Namaste {{firstName|Collector}}, artisans at our Mithila hub have inspected and cushioned order {{shortOrderId}} with protective archival wrapping ahead of courier pickup.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Contents", "{{itemsSummary}}",
                                "Destination", "{{shippingAddress|Saved Address}}"
                        ),
                        itemsLedgerBlock(),
                        "Track Order {{shortOrderId}}",
                        "{{orderUrl}}"
                ),
                "Order {{shortOrderId}} is packed & ready for courier pickup from our Bihar studio. Track: {{orderUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_order_packed_v1",
                "en",
                "Great news *{{firstName|Collector}}*! Your *MaithilHaat* order *{{shortOrderId}}* ({{itemsSummary}}) has been quality-checked and safely packed at our Bihar studio. Courier pickup is next! {{orderUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Your Order {{shortOrderId}} is packed & quality-checked, awaiting courier pickup. Track: {{orderUrl}}"
        );
        ensurePush(
                key,
                "Order {{shortOrderId}} Packed",
                "Your Mithila pieces are cushioned & ready for dispatch.",
                "/orders/{{orderId}}"
        );
    }

    private void seedOrderShipped() {
        String key = MaithilConstants.ORDER_SHIPPED_EVENT;
        ensureEmail(
                        key,
                        "Shipped from Bihar: Order {{shortOrderId}} is On the Way!",
                        brandEmail(
                                "IN TRANSIT",
                                "Your artwork has shipped",
                                "Namaste {{firstName|Collector}}, your order {{shortOrderId}} has left our Mithila fulfillment hub and is traveling toward {{city|your city}}.",
                                detailBox(
                                        "Order Reference", "{{shortOrderId}}",
                                        "Shipment Status", "In Transit",
                                        "Shipping To", "{{shippingAddress|Saved Address}}"
                                ),
                                itemsLedgerBlock(),
                                "Track Shipment Live",
                                "{{trackingUrl}}"
                        ),
                        "Order {{shortOrderId}} has shipped toward {{city}}. Items: {{itemsSummary}}. Track live: {{trackingUrl}}"
                );
        ensureWhatsapp(
                key,
                "maithilhaat_order_shipped_v1",
                "en",
                "*Shipped!* Namaste *{{firstName|Collector}}*, your *MaithilHaat* order *{{shortOrderId}}* is now in transit to *{{city}}, {{postalCode}}*.\n\n*Items:* {{itemsSummary}}\nTrack live journey: {{trackingUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Order {{shortOrderId}} has shipped and is en route to {{city}}. Track: {{trackingUrl}}"
        );
        ensurePush(
                key,
                "Order {{shortOrderId}} Shipped!",
                "Your parcel left our Bihar studio and is heading to {{city|you}}.",
                "/orders/{{orderId}}"
        );
    }

    private void seedOrderDelivered() {
        String key = MaithilConstants.ORDER_DELIVERED_EVENT;
        ensureEmail(
                key,
                "Delivered: Order {{shortOrderId}} Has Arrived — MaithilHaat",
                brandEmail(
                        "DELIVERED",
                        "Handmade stories have arrived",
                        "Namaste {{firstName|Collector}}, your MaithilHaat order {{shortOrderId}} has been delivered. Thank you for supporting Darbhanga & Madhubani artisans.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Delivered To", "{{shippingAddress|Saved Address}}",
                                "Total Paid", "₹{{toPay}}"
                        ),
                        itemsLedgerBlock(),
                        "View Receipt & Collect Again",
                        "{{orderUrl}}"
                ),
                "Order {{shortOrderId}} has been delivered! Thank you for supporting Mithila artisans. View details: {{orderUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_order_delivered_v1",
                "en",
                "*Delivered!* Namaste *{{firstName|Collector}}*, your *MaithilHaat* order *{{shortOrderId}}* ({{itemsSummary}}) has arrived. We hope these Bihar crafts brighten your home! Explore new drops: {{shopUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Order {{shortOrderId}} delivered! Thank you for supporting authentic Mithila artisans. Receipt: {{orderUrl}}"
        );
        ensurePush(
                key,
                "Order {{shortOrderId}} Delivered",
                "Your MaithilHaat pieces have arrived safely. Thank you for collecting craft!",
                "/orders/{{orderId}}"
        );
    }

    private void seedOrderCancelled() {
        String key = MaithilConstants.ORDER_CANCELLED_EVENT;
        ensureEmail(
                key,
                "Order {{shortOrderId}} Cancelled — MaithilHaat",
                brandEmail(
                        "ORDER CANCELLED",
                        "Cancellation confirmed for {{shortOrderId}}",
                        "Hi {{firstName|Collector}}, your MaithilHaat order {{shortOrderId}} has been cancelled. If any online payment of ₹{{toPay}} was captured, a refund will be initiated automatically within 5–7 business days.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Status", "Cancelled",
                                "Order Value", "₹{{toPay}}"
                        ),
                        "",
                        "Browse Catalog Again",
                        "{{shopUrl}}"
                ),
                "Order {{shortOrderId}} (INR {{toPay}}) has been cancelled. Any captured online payment refunds automatically in 5-7 business days."
        );
        ensureWhatsapp(
                key,
                "maithilhaat_order_cancelled_v1",
                "en",
                "Hi *{{firstName|Collector}}*, your MaithilHaat order *{{shortOrderId}}* (₹{{toPay}}) has been *cancelled*. Any online payment will be refunded within 5–7 business days. Support: {{supportEmail}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Order {{shortOrderId}} (INR {{toPay}}) cancelled. Any captured payment refunds in 5-7 business days."
        );
        ensurePush(
                key,
                "Order {{shortOrderId}} Cancelled",
                "Cancellation confirmed. Refunds (if paid online) process in 5–7 business days.",
                "/orders/{{orderId}}"
        );
    }

    private void seedOrderStatusUpdated() {
        String key = MaithilConstants.ORDER_STATUS_UPDATED_EVENT;
        ensureEmail(
                key,
                "Order {{shortOrderId}} Update: {{statusLabel}} — MaithilHaat",
                brandEmail(
                        "ORDER UPDATE",
                        "Status changed to {{statusLabel}}",
                        "Namaste {{firstName|Collector}}, the status of your MaithilHaat order {{shortOrderId}} has moved to {{statusLabel}}.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "New Status", "{{statusLabel}}",
                                "Destination", "{{shippingAddress|Saved Address}}"
                        ),
                        itemsLedgerBlock(),
                        "View Live Timeline",
                        "{{trackingUrl}}"
                ),
                "Order {{shortOrderId}} status is now {{statusLabel}}. Track live at {{trackingUrl}}."
        );
        ensureWhatsapp(
                key,
                "maithilhaat_order_update_v1",
                "en",
                "Namaste *{{firstName|Collector}}*, your *MaithilHaat* order *{{shortOrderId}}* status is now *{{statusLabel}}*.\nTrack timeline: {{trackingUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Order {{shortOrderId}} status updated to {{statusLabel}}. Track: {{trackingUrl}}"
        );
        ensurePush(
                key,
                "Order {{shortOrderId}}: {{statusLabel}}",
                "Tap to check live progress for your handcrafted pieces.",
                "/orders/{{orderId}}"
        );
    }

    private void seedUserProfileUpdated() {
        String key = MaithilConstants.USER_PROFILE_UPDATED_EVENT;
        ensureEmail(
                key,
                "Profile Updated — MaithilHaat Collector Account",
                brandEmail(
                        "SECURITY NOTICE",
                        "Account Details Updated",
                        "Namaste {{firstName|Collector}}, your MaithilHaat collector profile ({{email}}) was just updated. If you made this change, no action is needed.",
                        detailBox(
                                "Account Holder", "{{fullName|Collector}}",
                                "Primary Email", "{{email}}",
                                "Phone Number", "{{phoneNumber|Not Provided}}"
                        ),
                        "",
                        "Review My Profile",
                        "{{profileUrl}}"
                ),
                "Namaste {{firstName|Collector}}, your MaithilHaat profile ({{email}}) has been updated. Review: {{profileUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_profile_updated_v1",
                "en",
                "Namaste *{{firstName|Collector}}*, your *MaithilHaat* account details were updated successfully.\n\nIf you did not authorize this change, contact {{supportEmail}} immediately."
        );
        ensureSms(
                key,
                "MaithilHaat: Your collector profile was updated. If not done by you, contact support@maithilart.in immediately."
        );
        ensurePush(
                key,
                "Profile Updated",
                "Your MaithilHaat profile details were saved successfully.",
                "/profile"
        );
    }

    private void seedNewsletterSubscribed() {
        String key = MaithilConstants.NEWSLETTER_SUBSCRIBED_EVENT;
        ensureEmail(
                key,
                "Welcome to MaithilHaat Atelier Dispatch — Curated Art Drops",
                brandEmail(
                        "CURATED DISPATCH",
                        "You Are On The Atelier List",
                        "Namaste {{firstName|Collector}}, thank you for subscribing to MaithilHaat dispatches. Receive early access to limited Madhubani editions, festival hampers, and artisan stories.",
                        detailBox(
                                "Subscribed Email", "{{email}}",
                                "Edition Focus", "Madhubani · Sikki · Handloom",
                                "Manage Alerts", "1-Click Unsubscribe Available"
                        ),
                        "<p style=\"margin:16px 0 0;font-size:12px;color:#71717a;\">Want fewer emails? <a href=\"{{unsubscribeUrl}}\" style=\"color:#a5b4fc;\">Manage preferences or unsubscribe</a>.</p>",
                        "Browse Latest Artworks",
                        "{{shopUrl}}"
                ),
                "Welcome to MaithilHaat Atelier Dispatch ({{email}}). Browse latest artworks: {{shopUrl}}. Unsubscribe: {{unsubscribeUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_newsletter_subscribed_v1",
                "en",
                "Namaste *{{firstName|Collector}}*! You are now subscribed to *MaithilHaat* Atelier Drops & Festival Editions. Explore latest craft: {{shopUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Subscribed to new Mithila craft drops & festival editions! Explore now: {{shopUrl}}"
        );
        ensurePush(
                key,
                "Atelier Dispatch Active",
                "You'll receive early alerts on new Madhubani artworks and studio drops.",
                "/shop"
        );
    }

    private void seedCartAbandoned() {
        String key = MaithilConstants.CART_ABANDONED_EVENT;
        ensureEmail(
                key,
                "Your Handcrafted Pieces Are Still Waiting — MaithilHaat",
                brandEmail(
                        "ATELIER REMINDER",
                        "Complete Your Mithila Selection",
                        "Namaste {{firstName|Collector}}, you left {{itemsCount|1}} handcrafted item(s) in your MaithilHaat cart. Studio editions are crafted in small batches — reserve yours before stock runs out.",
                        detailBox(
                                "Items Waiting", "{{itemsCount|1}} curated piece(s)",
                                "Origin Studio", "Darbhanga & Madhubani",
                                "Checkout Options", "UPI · Cards · COD Available"
                        ),
                        "",
                        "Return to Your Cart",
                        "{{cartUrl}}"
                ),
                "Namaste {{firstName|Collector}}, {{itemsCount|1}} item(s) are waiting in your MaithilHaat cart. Checkout here: {{cartUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_cart_abandoned_v1",
                "en",
                "Namaste *{{firstName|Collector}}*, your handcrafted Mithila selection ({{itemsCount|1}} item) is still waiting in your cart!\nComplete checkout before small-batch stock runs out: {{cartUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: {{itemsCount|1}} curated item(s) still in your cart! Complete checkout while stock lasts: {{cartUrl}}"
        );
        ensurePush(
                key,
                "Items waiting in your cart",
                "Complete your MaithilHaat order before limited artisan stock sells out.",
                "/cart"
        );
    }

    private void seedOrderConfirmed() {
        String key = MaithilConstants.ORDER_CONFIRMED_EVENT;
        ensureEmail(
                key,
                "Order {{shortOrderId}} Confirmed — Artisan Studio Assigned",
                brandEmail(
                        "ORDER CONFIRMED",
                        "Confirmed, {{firstName|Collector}}",
                        "Great news! Your order {{shortOrderId}} is confirmed and queued with our Mithila studio artisans for hand-inspection and protective craft packaging.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Current Status", "Confirmed",
                                "Delivering To", "{{shippingAddress|Saved Address}}"
                        ),
                        itemsLedgerBlock(),
                        "Track Order {{shortOrderId}}",
                        "{{trackingUrl}}"
                ),
                "Order {{shortOrderId}} is confirmed! Our artisans are preparing your pieces. Track: {{trackingUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_order_confirmed_v1",
                "en",
                "Namaste *{{firstName|Collector}}*, your *MaithilHaat* order *{{shortOrderId}}* is *CONFIRMED*!\n*Items:* {{itemsSummary}}\n*Destination:* {{city}}\nTrack live: {{trackingUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Order {{shortOrderId}} is CONFIRMED ({{itemsCount|1}} item). Track progress: {{trackingUrl}}"
        );
        ensurePush(
                key,
                "Order {{shortOrderId}} Confirmed",
                "Our studio team has accepted your order for artisan inspection.",
                "/orders/{{orderId}}"
        );
    }

    private void seedOrderProcessing() {
        String key = MaithilConstants.ORDER_PROCESSING_EVENT;
        ensureEmail(
                key,
                "Artisan Preparation Underway for Order {{shortOrderId}}",
                brandEmail(
                        "IN PREPARATION",
                        "Artisans At Work, {{firstName|Collector}}",
                        "Your handcrafted items in order {{shortOrderId}} are currently undergoing final finishing and quality checks in our Bihar studio.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Current Stage", "In Artisan Processing",
                                "Destination", "{{shippingAddress|Saved Address}}"
                        ),
                        itemsLedgerBlock(),
                        "Track Order Progress",
                        "{{trackingUrl}}"
                ),
                "Order {{shortOrderId}} is in artisan preparation and quality check. Track: {{trackingUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_order_processing_v1",
                "en",
                "Namaste *{{firstName|Collector}}*, your *MaithilHaat* order *{{shortOrderId}}* is now in artisan quality check & preparation.\nTrack live: {{trackingUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Order {{shortOrderId}} is undergoing quality check & artisan preparation. Track: {{trackingUrl}}"
        );
        ensurePush(
                key,
                "Preparing Order {{shortOrderId}}",
                "Your Mithila crafts are in final studio preparation.",
                "/orders/{{orderId}}"
        );
    }

    private void seedOrderOutForDelivery() {
        String key = MaithilConstants.ORDER_OUT_FOR_DELIVERY_EVENT;
        ensureEmail(
                key,
                "Out for Delivery Today — Order {{shortOrderId}}",
                brandEmail(
                        "OUT FOR DELIVERY",
                        "Arriving Today, {{firstName|Collector}}!",
                        "Your MaithilHaat courier is out for final delivery for order {{shortOrderId}}. Please keep your phone accessible at {{shippingAddress|your delivery address}}.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Current Stage", "Out for Delivery",
                                "Delivering To", "{{shippingAddress|Saved Address}}"
                        ),
                        itemsLedgerBlock(),
                        "View Delivery Status",
                        "{{trackingUrl}}"
                ),
                "Order {{shortOrderId}} is OUT FOR DELIVERY today to {{shippingAddress}}. Track: {{trackingUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_out_for_delivery_v1",
                "en",
                "Great news *{{firstName|Collector}}*! Your *MaithilHaat* order *{{shortOrderId}}* is *OUT FOR DELIVERY* today to {{city}}.\nTrack live: {{trackingUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Order {{shortOrderId}} is OUT FOR DELIVERY today! Please stay reachable at your delivery address."
        );
        ensurePush(
                key,
                "Arriving Today: Order {{shortOrderId}}",
                "Our delivery partner is on the way with your MaithilHaat package.",
                "/orders/{{orderId}}"
        );
    }

    private void seedOrderAddressUpdated() {
        String key = MaithilConstants.ORDER_ADDRESS_UPDATED_EVENT;
        ensureEmail(
                key,
                "Delivery Address Updated for Order {{shortOrderId}} — MaithilHaat",
                brandEmail(
                        "ADDRESS UPDATED",
                        "New Delivery Destination Saved",
                        "Namaste {{firstName|Collector}}, we have updated the delivery address for order {{shortOrderId}} as requested prior to dispatch.",
                        detailBox(
                                "Order Reference", "{{shortOrderId}}",
                                "Updated Address", "{{shippingAddress|Updated Address}}",
                                "Order Status", "{{statusLabel|Active}}"
                        ),
                        "",
                        "Verify Order Details",
                        "{{orderUrl}}"
                ),
                "Delivery address updated for order {{shortOrderId}} to {{shippingAddress}}. View: {{orderUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_address_updated_v1",
                "en",
                "Namaste *{{firstName|Collector}}*, delivery address for *MaithilHaat* order *{{shortOrderId}}* has been updated to: {{shippingAddress}}.\nVerify: {{orderUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Delivery address updated for order {{shortOrderId}}. Review details: {{orderUrl}}"
        );
        ensurePush(
                key,
                "Address Updated: Order {{shortOrderId}}",
                "Your updated shipping destination has been saved.",
                "/orders/{{orderId}}"
        );
    }

    private void seedPaymentRefunded() {
        String key = MaithilConstants.PAYMENT_REFUNDED_EVENT;
        ensureEmail(
                key,
                "Refund Processed (₹{{refundAmount|amount}}) for Order {{shortOrderId}} — MaithilHaat",
                brandEmail(
                        "REFUND PROCESSED",
                        "Your Refund Has Been Initiated",
                        "Namaste {{firstName|Collector}}, a refund of ₹{{refundAmount}} for order {{shortOrderId}} has been processed to your original payment method. Bank settlement typically completes within 5-7 business days.",
                        detailBox(
                                "Refund Amount", "₹{{refundAmount}}",
                                "Order Reference", "{{shortOrderId}}",
                                "Reason", "{{reason|Customer order refund}}"
                        ),
                        "",
                        "View Order & Refund Status",
                        "{{orderUrl}}"
                ),
                "Refund of INR {{refundAmount}} initiated for order {{shortOrderId}} ({{reason}}). Allow 5-7 business days for bank credit. {{orderUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_payment_refunded_v1",
                "en",
                "Namaste *{{firstName|Collector}}*, your refund of *₹{{refundAmount}}* for *MaithilHaat* order *{{shortOrderId}}* has been initiated.\n*Reason:* {{reason}}\nBank credit takes 5-7 business days.\nDetails: {{orderUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat: Refund of INR {{refundAmount}} initiated for order {{shortOrderId}}. Credit in 5-7 business days. {{orderUrl}}"
        );
        ensurePush(
                key,
                "Refund Initiated: ₹{{refundAmount}}",
                "Refund for order {{shortOrderId}} is on its way to your source account.",
                "/orders/{{orderId}}"
        );
    }

    private void seedProductCreated() {
        String key = MaithilConstants.PRODUCT_CREATED;
        ensureEmail(
                key,
                "[Studio Catalog] New Artwork Published: {{productName|New Listing}}",
                brandEmail(
                        "CATALOG CREATED",
                        "New Listing Added to Atelier",
                        "Product listing \"{{productName|New Product}}\" has been created with {{variantsCount|1}} variant(s) and queued for inventory initialization.",
                        detailBox(
                                "Artwork Name", "{{productName|New Listing}}",
                                "Product ID", "{{productId}}",
                                "Variants", "{{variantsCount|1}} SKU(s)"
                        ),
                        "",
                        "Inspect Catalog in Manager",
                        "{{adminUrl}}"
                ),
                "Catalog Created: {{productName}} (ID: {{productId}}) with {{variantsCount|1}} variant(s)."
        );
        ensureWhatsapp(
                key,
                "maithilhaat_admin_product_created_v1",
                "en",
                "[MaithilHaat Ops] New product published: *{{productName}}* ({{variantsCount|1}} variants). Inspect: {{productUrl}}"
        );
        ensureSms(
                key,
                "MaithilHaat Ops: New product {{productName}} added with {{variantsCount|1}} variants."
        );
        ensurePush(
                key,
                "Catalog Published: {{productName}}",
                "New listing created with {{variantsCount|1}} variant(s).",
                "/admin"
        );
    }

    private void seedProductUpdated() {
        String key = MaithilConstants.PRODUCT_UPDATED;
        ensureEmail(
                key,
                "[Studio Catalog] Product Updated: {{productName|Listing}}",
                brandEmail(
                        "CATALOG UPDATED",
                        "Listing Synchronized",
                        "Product listing \"{{productName|Artwork}}\" has been updated and synced across product catalog and inventory stock tables.",
                        detailBox(
                                "Artwork Name", "{{productName|Artwork}}",
                                "Product ID", "{{productId}}",
                                "Public Link", "{{productUrl}}"
                        ),
                        "",
                        "Open Product Listing",
                        "{{productUrl}}"
                ),
                "Catalog Updated: {{productName}} (ID: {{productId}}). Link: {{productUrl}}"
        );
        ensureWhatsapp(
                key,
                "maithilhaat_admin_product_updated_v1",
                "en",
                "[MaithilHaat Ops] Product updated & inventory synced: *{{productName}}* ({{productId}})."
        );
        ensureSms(
                key,
                "MaithilHaat Ops: Product {{productName}} updated and inventory synced."
        );
        ensurePush(
                key,
                "Catalog Updated: {{productName}}",
                "Product metadata and variant stock levels synced.",
                "/admin"
        );
    }

    private void seedProductDeleted() {
        String key = MaithilConstants.PRODUCT_DELETED;
        ensureEmail(
                key,
                "[Studio Catalog] Product Archived: {{productName|Listing}}",
                brandEmail(
                        "CATALOG ARCHIVED",
                        "Listing Deactivated",
                        "Product \"{{productName|Artwork}}\" ({{productId}}) was archived/deleted. Available stock has been safely zeroed in inventory-service.",
                        detailBox(
                                "Artwork Name", "{{productName|Artwork}}",
                                "Product ID", "{{productId}}",
                                "Inventory Action", "Available stock zeroed"
                        ),
                        "",
                        "Open Admin Dashboard",
                        "{{adminUrl}}"
                ),
                "Catalog Archived: {{productName}} (ID: {{productId}}). Available stock zeroed."
        );
        ensureWhatsapp(
                key,
                "maithilhaat_admin_product_deleted_v1",
                "en",
                "[MaithilHaat Ops] Product archived: *{{productName}}* ({{productId}}). Available stock zeroed."
        );
        ensureSms(
                key,
                "MaithilHaat Ops: Product {{productName}} ({{productId}}) archived; available stock zeroed."
        );
        ensurePush(
                key,
                "Catalog Archived: {{productName}}",
                "Product deactivated and available stock zeroed.",
                "/admin"
        );
    }

    private void seedInventoryLowStock() {
        String key = MaithilConstants.INVENTORY_LOW_STOCK_EVENT;
        ensureEmail(
                key,
                "[Inventory Alert] Low/Zero Stock Detected ({{lowStockCount|1}} variant)",
                brandEmail(
                        "LOW STOCK ALERT",
                        "Replenishment Recommended",
                        "Inventory monitoring flagged {{lowStockCount|1}} variant(s) at or below threshold ({{threshold|5}} units), including {{outOfStockCount|0}} out-of-stock SKU(s).",
                        detailBox(
                                "Low Stock Variants", "{{lowStockCount|1}} SKU(s)",
                                "Out of Stock", "{{outOfStockCount|0}} SKU(s)",
                                "Warehouse", "{{warehouseCode|DEFAULT}}"
                        ),
                        "",
                        "Manage Inventory",
                        "{{adminUrl}}"
                ),
                "Low Stock Alert: {{lowStockCount|1}} variant(s) <= {{threshold|5}} ({{outOfStockCount|0}} out of stock) in {{warehouseCode|DEFAULT}}."
        );
        ensureWhatsapp(
                key,
                "maithilhaat_admin_low_stock_v1",
                "en",
                "[MaithilHaat Inventory Alert] *{{lowStockCount|1}}* variant(s) <= threshold *{{threshold|5}}* (*{{outOfStockCount|0}}* out of stock). Warehouse: {{warehouseCode|DEFAULT}}."
        );
        ensureSms(
                key,
                "MaithilHaat Alert: {{lowStockCount|1}} SKU(s) low stock (<= {{threshold|5}}), {{outOfStockCount|0}} out of stock."
        );
        ensurePush(
                key,
                "Low Stock Alert ({{lowStockCount|1}} SKU)",
                "{{outOfStockCount|0}} out of stock · threshold {{threshold|5}}. Tap to restock.",
                "/admin"
        );
    }

    private void seedProductReviewSubmitted() {
        String key = MaithilConstants.PRODUCT_REVIEW_SUBMITTED;
        ensureEmail(
                key,
                "[New {{rating|5}}★ Review] {{productName|MaithilHaat Artwork}} — by {{reviewerName|Collector}}",
                brandEmail(
                        "COLLECTOR REVIEW",
                        "New {{rating|5}}★ Review Submitted",
                        "{{reviewerName|A collector}} just rated {{productName|a MaithilHaat artwork}} {{rating|5}} out of 5 stars.",
                        detailBox(
                                "Artwork", "{{productName|MaithilHaat Artwork}}",
                                "Reviewer", "{{reviewerName|Collector}}",
                                "Rating & Title", "{{rating|5}}★ — {{title|Collector Feedback}}"
                        ),
                        "<p style='margin:14px 0;padding:12px 14px;background:#faf7f2;border-left:3px solid #7c2d12;border-radius:6px;font-size:13px;color:#3f2e24;'>{{comment|No written comment provided.}}</p>",
                        "Moderate Reviews in HaatManager",
                        "{{adminUrl}}"
                ),
                "New {{rating|5}}★ review on {{productName|MaithilHaat Artwork}} by {{reviewerName|Collector}}: {{title}} — {{comment}}"
        );
    }

    private void ensureEmail(String templateKey, String subject, String htmlBody, String textBody) {
        Optional<NotificationTemplate> existing =
                templateRepo.findFirstByTemplateKeyAndChannelOrderByVersionDesc(templateKey, MaithilConstants.EMAIL);
        if (existing.isPresent()) {
            return;
        }
        NotificationTemplate meta = createMeta(templateKey, MaithilConstants.EMAIL);
        EmailTemplate email = new EmailTemplate();
        email.setTemplateId(meta.getId());
        email.setSubject(subject);
        email.setHtmlBody(htmlBody);
        email.setTextBody(textBody);
        emailRepo.save(email);
    }

    private void ensureWhatsapp(String templateKey, String providerTemplateName, String languageCode, String bodyTemplate) {
        Optional<NotificationTemplate> existing =
                templateRepo.findFirstByTemplateKeyAndChannelOrderByVersionDesc(templateKey, MaithilConstants.WHATSAPP);
        if (existing.isPresent()) {
            return;
        }
        NotificationTemplate meta = createMeta(templateKey, MaithilConstants.WHATSAPP);
        WhatsappTemplate wa = new WhatsappTemplate();
        wa.setTemplateId(meta.getId());
        wa.setProviderTemplateName(providerTemplateName);
        wa.setLanguageCode(languageCode);
        wa.setBodyTemplate(bodyTemplate);
        whatsappRepo.save(wa);
    }

    private void ensureSms(String templateKey, String message) {
        Optional<NotificationTemplate> existing =
                templateRepo.findFirstByTemplateKeyAndChannelOrderByVersionDesc(templateKey, MaithilConstants.SMS);
        if (existing.isPresent()) {
            return;
        }
        NotificationTemplate meta = createMeta(templateKey, MaithilConstants.SMS);
        SmsTemplate sms = new SmsTemplate();
        sms.setTemplateId(meta.getId());
        sms.setMessage(message);
        smsRepo.save(sms);
    }

    private void ensurePush(String templateKey, String title, String body, String deepLink) {
        Optional<NotificationTemplate> existing =
                templateRepo.findFirstByTemplateKeyAndChannelOrderByVersionDesc(templateKey, MaithilConstants.PUSH);
        if (existing.isPresent()) {
            return;
        }
        NotificationTemplate meta = createMeta(templateKey, MaithilConstants.PUSH);
        PushTemplate push = new PushTemplate();
        push.setTemplateId(meta.getId());
        push.setTitle(title);
        push.setBody(body);
        push.setDeepLink(deepLink);
        pushRepo.save(push);
    }

    private NotificationTemplate createMeta(String key, String channel) {
        NotificationTemplate t = new NotificationTemplate();
        t.setTemplateKey(key);
        t.setChannel(channel);
        t.setVersion(1);
        t.setActive(Boolean.TRUE);
        return templateRepo.save(t);
    }

    private String detailBox(String k1, String v1, String k2, String v2, String k3, String v3) {
        return "<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#09090b;border:1px solid #27272a;border-radius:12px;margin:20px 0;\">"
                + detailRow(k1, v1, false)
                + detailRow(k2, v2, false)
                + detailRow(k3, v3, true)
                + "</table>";
    }

    private String detailRow(String label, String val, boolean last) {
        String border = last ? "" : "border-bottom:1px solid #18181b;";
        return "<tr>"
                + "<td style=\"padding:12px 16px;" + border + "color:#a1a1aa;font-size:12px;font-family:monospace;text-transform:uppercase;\">" + label + "</td>"
                + "<td style=\"padding:12px 16px;" + border + "text-align:right;color:#ffffff;font-size:13px;font-weight:600;\">" + val + "</td>"
                + "</tr>";
    }

    private String itemsLedgerBlock() {
        return "<div style=\"margin:20px 0;padding:16px;background:#09090b;border:1px solid #27272a;border-radius:12px;\">"
                + "<div style=\"font-family:monospace;font-size:11px;letter-spacing:1.2px;text-transform:uppercase;color:#818cf8;margin-bottom:8px;\">Atelier Selection</div>"
                + "<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\">{{itemsHtmlRows}}</table>"
                + "</div>";
    }

    private String brandEmail(
            String badge,
            String headline,
            String intro,
            String summaryTable,
            String middleBlock,
            String ctaLabel,
            String ctaUrl) {
        return "<!DOCTYPE html><html><body style=\"margin:0;padding:24px 12px;background:#09090b;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#f4f4f5;\">"
                + "<table width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:600px;margin:0 auto;background:#111116;border:1px solid #27272a;border-radius:16px;overflow:hidden;\">"
                + "<tr><td style=\"height:3px;background:linear-gradient(90deg,#6366f1,#8b5cf6,#f59e0b);\"></td></tr>"
                + "<tr><td style=\"padding:28px 28px 16px;\">"
                + "<div style=\"font-size:13px;font-weight:700;color:#ffffff;letter-spacing:-0.3px;\">Maithil<span style=\"color:#818cf8;\">Haat</span> <span style=\"color:#71717a;font-weight:400;font-size:11px;margin-left:6px;\">MITHILA ATELIER</span></div>"
                + "<div style=\"display:inline-block;margin-top:18px;padding:4px 10px;border-radius:999px;background:rgba(99,102,241,0.14);border:1px solid rgba(99,102,241,0.35);color:#a5b4fc;font-family:monospace;font-size:10px;letter-spacing:1.4px;\">" + badge + "</div>"
                + "<h1 style=\"margin:14px 0 8px;font-size:24px;line-height:1.25;color:#ffffff;font-weight:600;\">" + headline + "</h1>"
                + "<p style=\"margin:0;font-size:14px;line-height:1.65;color:#a1a1aa;\">" + intro + "</p>"
                + summaryTable
                + middleBlock
                + "<div style=\"margin:24px 0 8px;\">"
                + "<a href=\"" + ctaUrl + "\" style=\"display:inline-block;padding:12px 22px;background:#6366f1;color:#ffffff;text-decoration:none;border-radius:10px;font-size:14px;font-weight:600;\">" + ctaLabel + " →</a>"
                + "</div>"
                + "</td></tr>"
                + "<tr><td style=\"padding:16px 28px 24px;border-top:1px solid #27272a;font-size:12px;color:#71717a;\">"
                + "Direct from Darbhanga &amp; Madhubani Studios · Need help? Write to <a href=\"mailto:{{supportEmail}}\" style=\"color:#a5b4fc;\">{{supportEmail}}</a>"
                + "</td></tr>"
                + "</table></body></html>";
    }
}
