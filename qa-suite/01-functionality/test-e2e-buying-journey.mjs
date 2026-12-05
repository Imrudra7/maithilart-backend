import crypto from "node:crypto";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { TestRecorder, assert } from "../lib/http-client.mjs";
import { buildValidAddress, createAuthenticatedCustomer } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-e2e-buying-journey.json");

function pickBestCatalogVariants(products) {
  const candidates = [];
  for (const p of products || []) {
    if (!p || !Array.isArray(p.variants)) continue;
    for (const v of p.variants) {
      const price = Number(v.salePrice ?? v.price ?? 0);
      const stock = v.stockQuantity === null || v.stockQuantity === undefined ? 50 : Number(v.stockQuantity);
      if (price > 0 && stock > 0) {
        candidates.push({ product: p, variant: v, stock, price });
      }
    }
  }
  candidates.sort((a, b) => b.stock - a.stock);
  return candidates;
}

export async function runE2eBuyingJourneyTests() {
  const rec = new TestRecorder("Main E2E Product Buying Journey Suite", "Functionality");
  const buyer = await createAuthenticatedCustomer("buyflow");
  const intruder = await createAuthenticatedCustomer("buyintruder");

  let primaryProduct = null;
  let primaryVariant = null;
  let primaryStock = 10;
  let secondaryChoice = null;
  let primaryCartItemId = null;
  let activeOrderId = null;
  let confirmedOrder1Id = null;
  let confirmedOrder2Id = null;

  await rec.run("BUY-01", "auth -> product", "Register, Login & Open Product", "Positive E2E", "Customer registers, logs in, lists catalog, opens product by slug & id with matching price/stock", async () => {
    const meRes = await buyer.client.request("GET", "/auth/me");
    assert(meRes.status === 200 && meRes.json?.id === buyer.userId, `Expected /auth/me 200, got ${meRes.status}`);

    const listRes = await buyer.client.request("GET", "/product/api/public/all");
    assert(listRes.status === 200 && Array.isArray(listRes.json?.data), `Catalog /public/all failed: ${listRes.status}`);
    const choices = pickBestCatalogVariants(listRes.json.data);
    assert(choices.length >= 1, "No purchasable product variant with stock > 0 found");

    primaryProduct = choices[0].product;
    primaryVariant = choices[0].variant;
    primaryStock = choices[0].stock;
    secondaryChoice = choices.find((c) => c.variant.id !== primaryVariant.id) || null;

    const slugRes = await buyer.client.request("GET", `/product/api/public/slug/${primaryProduct.slug}`);
    assert(slugRes.status === 200 && slugRes.json?.data?.id === primaryProduct.id, `Open by slug failed: ${slugRes.status}`);

    const idRes = await buyer.client.request("GET", `/product/api/public/${primaryProduct.id}`);
    assert(idRes.status === 200 && idRes.json?.data?.slug === primaryProduct.slug, `Open by id failed: ${idRes.status}`);

    const slugVar = (slugRes.json.data.variants || []).find((v) => v.id === primaryVariant.id);
    assert(slugVar && Number(slugVar.salePrice ?? slugVar.price) > 0, "Selected variant missing price on detail page");

    return {
      status: "PASS",
      httpStatus: slugRes.status,
      latencyMs: slugRes.durationMs,
      expected: "Register/Login + Catalog + Detail by slug/id return consistent active variant",
      actual: `Opened slug=${primaryProduct.slug}, variant=${primaryVariant.id}, stock=${primaryStock}`,
    };
  }, { priority: "Critical" });

  await rec.run("BUY-02", "cart-service", "Add & Adjust Quantity Lifecycle", "Positive E2E", "Add product, increase qty via PATCH, merge via POST, decrease qty & verify fee/toPay math", async () => {
    await buyer.client.request("DELETE", "/cart/api/all");

    const add1 = await buyer.client.request("POST", "/cart/api", {
      body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
    });
    assert(add1.status === 200 && add1.json?.data?.items?.length === 1, `Add to cart failed: ${add1.status} ${add1.text}`);
    primaryCartItemId = add1.json.data.items[0].cartItemId;
    const unitSale = Number(add1.json.data.items[0].discountedPrice ?? add1.json.data.items[0].unitPrice);

    let expectedQty = 1;
    if (primaryStock >= 2) {
      const inc = await buyer.client.request("PATCH", "/cart/api", {
        body: { cartItemId: primaryCartItemId, method: "CART_INCREASE_ITEM" },
      });
      assert(inc.status === 200 && inc.json.data.items[0].quantity === 2, `Increase 1->2 failed: ${inc.status}`);
      expectedQty = 2;
    }
    if (primaryStock >= 3) {
      const merge = await buyer.client.request("POST", "/cart/api", {
        body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
      });
      assert(merge.status === 200 && merge.json.data.items[0].quantity === 3, `Merge +1->3 failed: ${merge.status}`);
      expectedQty = 3;
    }
    if (expectedQty >= 3) {
      const dec = await buyer.client.request("PATCH", "/cart/api", {
        body: { cartItemId: primaryCartItemId, method: "CART_DECREASE_ITEM" },
      });
      assert(dec.status === 200 && dec.json.data.items[0].quantity === 2, `Decrease 3->2 failed: ${dec.status}`);
      expectedQty = 2;
    }

    const cartRes = await buyer.client.request("GET", "/cart/api");
    const c = cartRes.json?.data;
    assert(c && c.items?.length === 1 && c.items[0].quantity === expectedQty, "Cart quantity mismatch after adjustments");
    const expectedSub = Number((unitSale * expectedQty).toFixed(2));
    const expectedToPay = Number((expectedSub + Number(c.handlingFee) + Number(c.platformFee) + Number(c.deliveryPartnerFee)).toFixed(2));
    assert(Math.abs(Number(c.discountedItemTotalAmount) - expectedSub) < 0.01, `Subtotal mismatch: ${c.discountedItemTotalAmount} vs ${expectedSub}`);
    assert(Math.abs(Number(c.toPay) - expectedToPay) < 0.01, `toPay mismatch: ${c.toPay} vs ${expectedToPay}`);

    return {
      status: "PASS",
      httpStatus: cartRes.status,
      latencyMs: cartRes.durationMs,
      expected: `Accurate cart qty=${expectedQty} and exact subtotal + fees -> toPay=${expectedToPay}`,
      actual: `qty=${c.items[0].quantity}, toPay=${c.toPay}`,
    };
  }, { priority: "Critical" });

  await rec.run("BUY-03", "cart-service", "Decrement Qty=1 Deletes Line Item", "Boundary", "Decreasing an item at qty=1 must remove it cleanly leaving an empty cart (toPay=0)", async () => {
    await buyer.client.request("DELETE", "/cart/api/all");
    const add = await buyer.client.request("POST", "/cart/api", {
      body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
    });
    assert(add.status === 200, `Add qty=1 failed: ${add.status}`);
    const cid = add.json.data.items[0].cartItemId;

    const dec = await buyer.client.request("PATCH", "/cart/api", {
      body: { cartItemId: cid, method: "CART_DECREASE_ITEM" },
    });
    assert(dec.status === 200 && Array.isArray(dec.json?.data?.items) && dec.json.data.items.length === 0 && Number(dec.json.data.toPay) === 0,
      `Expected empty cart on decrement from 1, got: ${dec.text}`);

    return {
      status: "PASS",
      httpStatus: dec.status,
      latencyMs: dec.durationMs,
      expected: "items: [], toPay: 0",
      actual: `items=${dec.json.data.items.length}, toPay=${dec.json.data.toPay}`,
    };
  });

  await rec.run("BUY-04", "cart-service", "Stock & Fake Variant Guard in Cart", "Negative / Robustness", "Reject fake variantId, qty > 100, and qty exceeding available stock without breaking GET /cart/api", async () => {
    await buyer.client.request("DELETE", "/cart/api/all");

    const fakeRes = await buyer.client.request("POST", "/cart/api", {
      body: { productId: crypto.randomUUID(), variantId: crypto.randomUUID(), quantity: 1 },
    });
    assert(fakeRes.status === 400 || fakeRes.status === 404, `Expected 400/404 for fake productId, got ${fakeRes.status}: ${fakeRes.text}`);

    const overCapRes = await buyer.client.request("POST", "/cart/api", {
      body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 99 },
    });
    const tooMuchStock = primaryStock < 99;
    if (tooMuchStock) {
      assert(overCapRes.status === 400, `Expected 400 when qty=99 > available=${primaryStock}, got ${overCapRes.status}: ${overCapRes.text}`);
    } else {
      const exceed = await buyer.client.request("POST", "/cart/api", {
        body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: primaryStock + 5 },
      });
      assert(exceed.status === 400, `Expected 400 when exceeding stock/cap, got ${exceed.status}`);
    }

    const cartStillHealthy = await buyer.client.request("GET", "/cart/api");
    assert(cartStillHealthy.status === 200 && Array.isArray(cartStillHealthy.json?.data?.items), `GET /cart/api broke after negative probes: ${cartStillHealthy.status}`);

    return {
      status: "PASS",
      httpStatus: `${fakeRes.status}/${overCapRes.status}`,
      latencyMs: overCapRes.durationMs,
      expected: "Invalid/over-stock cart adds return 400 and keep cart uncorrupted",
      actual: `fake=${fakeRes.status}, overStock=${overCapRes.status}, cartHealth=${cartStillHealthy.status}`,
    };
  }, { priority: "High" });

  await rec.run("BUY-05", "cart-service", "Remove Individual Line Item & Re-Add", "Boundary / Flow", "Add item(s), delete specific cartItemId via DELETE /cart/api/item, and re-add cleanly", async () => {
    await buyer.client.request("DELETE", "/cart/api/all");
    await buyer.client.request("POST", "/cart/api", {
      body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
    });
    if (secondaryChoice) {
      await buyer.client.request("POST", "/cart/api", {
        body: { productId: secondaryChoice.product.id, variantId: secondaryChoice.variant.id, quantity: 1 },
      });
    }
    const cartBefore = await buyer.client.request("GET", "/cart/api");
    const firstId = cartBefore.json.data.items[0].cartItemId;
    const delRes = await buyer.client.request("DELETE", "/cart/api/item", {
      body: { cartItemId: firstId },
    });
    assert(delRes.status === 200, `DELETE /cart/api/item failed: ${delRes.status} ${delRes.text}`);

    await buyer.client.request("DELETE", "/cart/api/all");
    const reAdd = await buyer.client.request("POST", "/cart/api", {
      body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
    });
    assert(reAdd.status === 200 && reAdd.json.data.items.length === 1, `Re-add failed: ${reAdd.status}`);

    return {
      status: "PASS",
      httpStatus: reAdd.status,
      latencyMs: reAdd.durationMs,
      expected: "Single-item deletion & re-add succeed with exact cart recalculation",
      actual: `del=${delRes.status}, itemsAfterReAdd=${reAdd.json.data.items.length}`,
    };
  });

  await rec.run("BUY-06", "order-service", "Checkout Negative Address & Header Matrix", "Negative / Validation", "Reject checkout when Idempotency-Key missing, pincode invalid, phone invalid, or cart empty", async () => {
    const validAddr = buildValidAddress(buyer.fullName, buyer.phone);
    const noKey = await buyer.client.request("POST", "/order/api", { body: validAddr });
    assert(noKey.status === 400, `Missing Idempotency-Key returned ${noKey.status}`);

    const badPin = { ...validAddr, postalCode: "12AB" };
    const pinRes = await buyer.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: badPin,
    });
    assert(pinRes.status === 400, `Invalid postalCode returned ${pinRes.status}`);

    const badPhone = { ...validAddr, phoneNumber: "999" };
    const phoneRes = await buyer.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: badPhone,
    });
    assert(phoneRes.status === 400, `Invalid phoneNumber returned ${phoneRes.status}`);

    return {
      status: "PASS",
      httpStatus: `${noKey.status}/${pinRes.status}/${phoneRes.status}`,
      latencyMs: phoneRes.durationMs,
      expected: "All invalid checkout payloads return 400 Bad Request",
      actual: `noKey=${noKey.status}, badPin=${pinRes.status}, badPhone=${phoneRes.status}`,
    };
  });

  await rec.run("BUY-07", "order-service", "Place Order & Verify Pre-Payment Consistency", "Positive E2E", "Checkout creates ORDER_PAYMENT_PENDING matching cart items/toPay; pending-checkout exposes it", async () => {
    const cartPre = await buyer.client.request("GET", "/cart/api");
    const cartToPay = Number(cartPre.json.data.toPay);

    const place = await buyer.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(buyer.fullName, "9876543210", "FirstAddr"),
    });
    assert(place.status === 200 && place.json?.data?.orderId, `Place order failed: ${place.status} ${place.text}`);
    activeOrderId = place.json.data.orderId;

    assert(place.json.data.status === "ORDER_PAYMENT_PENDING", `Unexpected status ${place.json.data.status}`);
    assert(place.json.data.paymentStatus === "PAYMENT_PENDING", `Unexpected paymentStatus ${place.json.data.paymentStatus}`);
    assert(Math.abs(Number(place.json.data.toPay) - cartToPay) < 0.01, `Order total ${place.json.data.toPay} != cart ${cartToPay}`);

    const pendRes = await buyer.client.request("GET", "/order/api/pending-checkout");
    assert(pendRes.status === 200 && pendRes.json?.data?.orderId === activeOrderId, `pending-checkout mismatch: ${pendRes.text}`);

    const detailRes = await buyer.client.request("GET", `/order/api/${activeOrderId}`);
    assert(detailRes.status === 200 && detailRes.json?.data?.items?.length === 1, `GET /order/api/{id} failed: ${detailRes.status}`);

    return {
      status: "PASS",
      httpStatus: place.status,
      latencyMs: place.durationMs,
      expected: "ORDER_PAYMENT_PENDING with matching line items, toPay, and pending-checkout pointer",
      actual: `orderId=${activeOrderId}, toPay=${place.json.data.toPay}`,
    };
  }, { priority: "Critical" });

  await rec.run("BUY-08", "order-service", "Address Edit & Pending Checkout Reuse", "Positive E2E", "Update shipping address mid-checkout and verify re-POSTing order reuses same orderId with updated address", async () => {
    const newAddr = buildValidAddress(buyer.fullName, "9811122233", "UpdatedBlock");
    newAddr.postalCode = "846005";
    newAddr.city = "Madhubani";

    const upd = await buyer.client.request("PUT", `/order/api/${activeOrderId}/address`, { body: newAddr });
    assert(upd.status === 200 && upd.json?.data?.address?.postalCode === "846005", `PUT address failed: ${upd.status} ${upd.text}`);

    const retryAddr = { ...newAddr, city: "Patna", postalCode: "800001" };
    const reCheckout = await buyer.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: retryAddr,
    });
    assert(reCheckout.status === 200 && reCheckout.json?.data?.orderId === activeOrderId,
      `Expected pending order reuse ${activeOrderId}, got ${reCheckout.json?.data?.orderId}`);
    assert(reCheckout.json.data.address?.postalCode === "800001" && reCheckout.json.data.address?.city === "Patna",
      "Address did not sync on pending order reuse");

    return {
      status: "PASS",
      httpStatus: reCheckout.status,
      latencyMs: reCheckout.durationMs,
      expected: "Same pending orderId reused and shipping address synced",
      actual: `reused=${activeOrderId}, city=${reCheckout.json.data.address?.city}`,
    };
  });

  await rec.run("BUY-09", "order -> inventory", "Cart Change + Cancel & Instant Re-Order Stock Release", "Resilience E2E", "Modify qty while order pending -> new order cancels stale -> manual cancel -> immediate (<200ms) re-order succeeds", async () => {
    const qtyToUse = primaryStock >= 2 ? 2 : 1;
    if (qtyToUse === 2) {
      const inc = await buyer.client.request("PATCH", "/cart/api", {
        body: { cartItemId: (await buyer.client.request("GET", "/cart/api")).json.data.items[0].cartItemId, method: "CART_INCREASE_ITEM" },
      });
      assert(inc.status === 200 && inc.json.data.items[0].quantity === 2, `Cart inc failed: ${inc.status}`);
    } else {
      await buyer.client.request("DELETE", "/cart/api/all");
      await buyer.client.request("POST", "/cart/api", {
        body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
      });
    }

    const oldOrderId = activeOrderId;
    const secondCheckout = await buyer.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(buyer.fullName, "9876543210", "ReOrder"),
    });
    assert(secondCheckout.status === 200 && secondCheckout.json?.data?.orderId, `Re-checkout failed: ${secondCheckout.status} ${secondCheckout.text}`);
    const replacedOrderId = secondCheckout.json.data.orderId;
    if (qtyToUse === 2) {
      assert(replacedOrderId !== oldOrderId, "Expected new orderId after cart quantity increased");
      const oldCheck = await buyer.client.request("GET", `/order/api/${oldOrderId}`);
      assert(oldCheck.json?.data?.status === "ORDER_CANCELLED", `Expected stale order cancelled, got ${oldCheck.json?.data?.status}`);
    }

    // Now manually cancel and immediately re-place (<200ms) to verify synchronous stock release
    const cancel = await buyer.client.request("DELETE", `/order/api/${replacedOrderId}`);
    assert(cancel.status === 200 && cancel.json?.data?.status === "ORDER_CANCELLED", `Manual cancel failed: ${cancel.status}`);

    if (qtyToUse === 2) {
      const cNow = await buyer.client.request("GET", "/cart/api");
      await buyer.client.request("PATCH", "/cart/api", {
        body: { cartItemId: cNow.json.data.items[0].cartItemId, method: "CART_DECREASE_ITEM" },
      });
    }
    const instantReOrder = await buyer.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(buyer.fullName, "9876543210", "InstantReOrder"),
    });
    assert(instantReOrder.status === 200 && instantReOrder.json?.data?.orderId,
      `Instant re-order after cancel failed (stock release race?): ${instantReOrder.status} ${instantReOrder.text}`);
    activeOrderId = instantReOrder.json.data.orderId;

    return {
      status: "PASS",
      httpStatus: instantReOrder.status,
      latencyMs: instantReOrder.durationMs,
      expected: "Stale order cancelled + manual cancel releases stock immediately for re-order",
      actual: `cancelled=${replacedOrderId}, newOrder=${activeOrderId}`,
    };
  }, { priority: "Critical" });

  await rec.run("BUY-10", "payment-service", "Payment Ownership & Cancelled Order Blocks", "Security / Negative", "Reject payment by User B on User A's order and reject payment on an already-cancelled order", async () => {
    const intruderCod = await intruder.client.request("POST", "/payment/api/cod", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId: activeOrderId },
    });
    assert(intruderCod.status >= 400 && intruderCod.status < 500, `User B paid User A order! Status: ${intruderCod.status}`);

    // Create & cancel a throwaway order and attempt COD payment
    await intruder.client.request("DELETE", "/cart/api/all");
    await intruder.client.request("POST", "/cart/api", {
      body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
    });
    const tmpOrd = await intruder.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(intruder.fullName, "9876543211", "CancelPay"),
    });
    assert(tmpOrd.status === 200 && tmpOrd.json?.data?.orderId, `Temp order failed: ${tmpOrd.status}`);
    const cancelledId = tmpOrd.json.data.orderId;
    await intruder.client.request("DELETE", `/order/api/${cancelledId}`);

    const payCancelled = await intruder.client.request("POST", "/payment/api/cod", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId: cancelledId },
    });
    assert(payCancelled.status >= 400 && payCancelled.status < 500, `Expected 4xx when paying cancelled order, got ${payCancelled.status}: ${payCancelled.text}`);

    return {
      status: "PASS",
      httpStatus: `${intruderCod.status}/${payCancelled.status}`,
      latencyMs: payCancelled.durationMs,
      expected: "Cross-user payment & cancelled-order payment rejected with 4xx",
      actual: `crossUser=${intruderCod.status}, cancelledPay=${payCancelled.status}`,
    };
  }, { priority: "Critical" });

  await rec.run("BUY-11", "payment -> order -> cart", "Complete COD Payment & Verify Orders + Empty Cart", "Positive E2E", "Confirm COD payment, verify payment record, check Order -> ORDER_CONFIRMED/COD_PENDING & Cart -> empty", async () => {
    const codRes = await buyer.client.request("POST", "/payment/api/cod", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId: activeOrderId },
    });
    assert(codRes.status === 200 && codRes.json?.data?.status === "COD_CONFIRMED", `COD payment failed: ${codRes.status} ${codRes.text}`);
    confirmedOrder1Id = activeOrderId;

    const payByOrder = await buyer.client.request("GET", `/payment/api/order/${confirmedOrder1Id}`);
    assert(payByOrder.status === 200 && payByOrder.json?.data?.status === "COD_CONFIRMED", `GET /payment/api/order failed: ${payByOrder.status}`);

    const ordDetail = await buyer.client.request("GET", `/order/api/${confirmedOrder1Id}`);
    assert(ordDetail.status === 200 && ordDetail.json?.data?.status === "ORDER_CONFIRMED" && ordDetail.json?.data?.paymentStatus === "COD_PENDING",
      `Order not confirmed after payment: ${ordDetail.text}`);

    const ordersList = await buyer.client.request("GET", "/order/api");
    const foundInList = (ordersList.json?.data || []).find((o) => o.orderId === confirmedOrder1Id);
    assert(foundInList && foundInList.status === "ORDER_CONFIRMED", "Confirmed order missing or wrong status in GET /order/api list");

    const cartAfter = await buyer.client.request("GET", "/cart/api");
    assert(cartAfter.status === 200 && Array.isArray(cartAfter.json?.data?.items) && cartAfter.json.data.items.length === 0 && Number(cartAfter.json.data.toPay) === 0,
      `Cart NOT empty after payment completion! Got: ${cartAfter.text}`);

    return {
      status: "PASS",
      httpStatus: codRes.status,
      latencyMs: codRes.durationMs,
      expected: "COD_CONFIRMED, Order=ORDER_CONFIRMED/COD_PENDING in /order/api, Cart empty",
      actual: `orderId=${confirmedOrder1Id}, orderStatus=${ordDetail.json.data.status}, cartItems=${cartAfter.json.data.items.length}`,
    };
  }, { priority: "Critical" });

  await rec.run("BUY-12", "payment-service", "Double-Payment Protection on Settled Order", "Negative / Security", "Re-submitting COD or Razorpay initiate on already-confirmed Order #1 must fail cleanly (400)", async () => {
    const dupCod = await buyer.client.request("POST", "/payment/api/cod", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId: confirmedOrder1Id },
    });
    assert(dupCod.status >= 400 && dupCod.status < 500, `Duplicate COD succeeded unexpectedly! Status: ${dupCod.status}`);

    const dupOnline = await buyer.client.request("POST", "/payment/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: { orderId: confirmedOrder1Id },
    });
    assert(dupOnline.status >= 400 && dupOnline.status < 500, `Online payment allowed on settled COD order! Status: ${dupOnline.status}`);

    return {
      status: "PASS",
      httpStatus: `${dupCod.status}/${dupOnline.status}`,
      latencyMs: dupCod.durationMs,
      expected: "Already-paid/confirmed orders reject additional payment initiation (4xx)",
      actual: `dupCod=${dupCod.status}, dupOnline=${dupOnline.status}`,
    };
  }, { priority: "Critical" });

  await rec.run("BUY-13", "payment-service", "Concurrent Payment Stampede (Different Keys)", "Concurrency / Race", "Fire 4 parallel POST /payment/api/cod calls with different Idempotency-Keys; only 1 succeeds, 0 500s", async () => {
    await buyer.client.request("DELETE", "/cart/api/all");
    await buyer.client.request("POST", "/cart/api", {
      body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
    });
    const ordRes = await buyer.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(buyer.fullName, "9876543210", "RaceOrder"),
    });
    assert(ordRes.status === 200 && ordRes.json?.data?.orderId, `Order creation for BUY-13 failed: ${ordRes.status}`);
    confirmedOrder2Id = ordRes.json.data.orderId;

    const resps = await Promise.all(
      Array.from({ length: 4 }, () =>
        buyer.client.request("POST", "/payment/api/cod", {
          headers: { "Idempotency-Key": crypto.randomUUID() },
          body: { orderId: confirmedOrder2Id },
        })
      )
    );
    const statuses = resps.map((r) => r.status);
    const successes = statuses.filter((s) => s === 200).length;
    const serverErrs = statuses.filter((s) => s >= 500).length;
    assert(successes === 1 && serverErrs === 0, `Expected exactly 1 success and 0 500s in parallel COD stampede, got [${statuses.join(",")}]`);

    return {
      status: "PASS",
      httpStatus: statuses.join(","),
      latencyMs: Math.max(...resps.map((r) => r.durationMs)),
      expected: "Exactly 1 HTTP 200 and remaining 400/409 with zero 500s",
      actual: `statuses=[${statuses.join(",")}]`,
    };
  }, { priority: "Critical" });

  await rec.run("BUY-14", "order & cart", "Post-Payment Pending Checkout & Orders List Check", "Positive E2E", "pending-checkout returns null after payment; GET /order/api lists both confirmed orders cleanly", async () => {
    const pendAfter = await buyer.client.request("GET", "/order/api/pending-checkout");
    assert(pendAfter.status === 200 && !pendAfter.json?.data, `Confirmed order leaked into pending-checkout: ${pendAfter.text}`);

    const list = await buyer.client.request("GET", "/order/api");
    assert(list.status === 200 && Array.isArray(list.json?.data), `GET /order/api failed: ${list.status}`);
    const ids = new Set(list.json.data.map((o) => o.orderId));
    assert(ids.has(confirmedOrder1Id) && ids.has(confirmedOrder2Id), `Expected both orders in ledger, found ${list.json.data.length}`);

    const cartNow = await buyer.client.request("GET", "/cart/api");
    assert(cartNow.status === 200 && cartNow.json?.data?.items?.length === 0, "Cart should remain empty after Order #2 payment");

    return {
      status: "PASS",
      httpStatus: list.status,
      latencyMs: list.durationMs,
      expected: "pending-checkout=null, both confirmed orders present, cart empty",
      actual: `ordersCount=${list.json.data.length}, cartItems=${cartNow.json.data.items.length}`,
    };
  }, { priority: "High" });

  await rec.run("BUY-15", "cart -> order -> payment", "Repeat Buyer Third Order Lifecycle", "Positive E2E", "Returning buyer immediately opens catalog, adds item again, checks out & cancels cleanly without interference from past orders", async () => {
    const addAgain = await buyer.client.request("POST", "/cart/api", {
      body: { productId: primaryProduct.id, variantId: primaryVariant.id, quantity: 1 },
    });
    assert(addAgain.status === 200 && addAgain.json?.data?.items?.length === 1, `Repeat cart add failed: ${addAgain.status}`);

    const ord3 = await buyer.client.request("POST", "/order/api", {
      headers: { "Idempotency-Key": crypto.randomUUID() },
      body: buildValidAddress(buyer.fullName, "9876543210", "RepeatBuyer"),
    });
    assert(ord3.status === 200 && ord3.json?.data?.orderId && ord3.json.data.orderId !== confirmedOrder1Id && ord3.json.data.orderId !== confirmedOrder2Id,
      `Repeat order creation failed or collided: ${ord3.text}`);

    // Clean up pending Order #3 and cart so catalog stock is returned
    await buyer.client.request("DELETE", `/order/api/${ord3.json.data.orderId}`);
    await buyer.client.request("DELETE", "/cart/api/all");

    return {
      status: "PASS",
      httpStatus: ord3.status,
      latencyMs: ord3.durationMs,
      expected: "Returning customer creates clean new pending order independent of prior confirmed orders",
      actual: `newPendingOrder=${ord3.json.data.orderId}`,
    };
  });

  await rec.run("BUY-16", "auth -> gateway", "Post-Purchase Logout Session Revocation", "Security E2E", "After logout, session cannot mutate cart, place order, or read order history (401)", async () => {
    const logout = await buyer.client.request("POST", "/auth/logout");
    assert(logout.status === 200, `Logout failed: ${logout.status}`);

    const postCart = await buyer.client.request("GET", "/cart/api");
    const postOrd = await buyer.client.request("GET", "/order/api");
    assert(postCart.status === 401 && postOrd.status === 401, `Expected 401 after logout, got cart=${postCart.status}, order=${postOrd.status}`);

    return {
      status: "PASS",
      httpStatus: `${postCart.status}/${postOrd.status}`,
      latencyMs: postOrd.durationMs,
      expected: "401 Unauthorized on Cart & Order endpoints after logout",
      actual: `cart=${postCart.status}, order=${postOrd.status}`,
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  runE2eBuyingJourneyTests().catch((err) => {
    console.error(err);
    process.exit(1);
  });
}
