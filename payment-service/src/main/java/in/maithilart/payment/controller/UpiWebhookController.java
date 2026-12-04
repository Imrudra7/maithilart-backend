package in.maithilart.payment.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/webhooks")
public class UpiWebhookController {

    @PostMapping("/upi")
    public ResponseEntity<String> handleUpiWebhook(@RequestBody Map<String, Object> payload) {
        System.out.println("Received UPI Webhook: " + payload);

        // Yahan event type check karein (jaise order.paid)
        String event = (String) payload.get("event");
        if ("order.paid".equals(event)) {
            Map<String, Object> data = (Map<String, Object>) payload.get("data");
            String orderId = (String) data.get("order_id");
            Object amount = data.get("amount");

            // TODO: Apne database mein order status ko SUCCESS update karein
            System.out.println("Payment successful for Order ID: " + orderId + " with Amount: " + amount);
        }

        return ResponseEntity.ok("Webhook received successfully");
    }
}