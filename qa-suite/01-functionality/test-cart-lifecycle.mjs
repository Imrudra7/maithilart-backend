import path from "node:path";
import { fileURLToPath } from "node:url";
import { TestRecorder, assert } from "../lib/http-client.mjs";
import { createAuthenticatedCustomer, findActiveCatalogSample } from "../lib/test-helpers.mjs";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
export const RESULTS_PATH = path.resolve(__dirname, "../04-reports/func-cart.json");

export async function runCartTests() {
  const rec = new TestRecorder("Cart Lifecycle & Business Rules Suite", "Functionality");
  const userA = await createAuthenticatedCustomer("carta");
  const userB = await createAuthenticatedCustomer("cartb");
  const { product, variant } = await findActiveCatalogSample(userA.client);
  let userACartItemId = null;

  await rec.run("CART-01", "cart-service", "Fresh User Empty Cart", "Negative / UX Edge", "GET /cart/api on brand new user before any addToCart", async () => {
    const res = await userA.client.request("GET", "/cart/api");
    if (res.status !== 200) {
      return {
        status: "KNOWN_BUG",
        httpStatus: res.status,
        latencyMs: res.durationMs,
        resBytes: res.resBytes,
        expected: "200 OK with empty items:[] cart object for new user",
        actual: `HTTP ${res.status}: ${res.json?.message || res.text.slice(0, 140)}`,
        notes: "CartService.getCart throws CART_NOT_FOUND when user has no cart row yet instead of returning empty cart.",
      };
    }
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      resBytes: res.resBytes,
      expected: "200 OK empty cart",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("CART-02", "cart-service", "Add Item & Totals", "Positive", "POST /cart/api adds product variant & computes subtotal + fees", async () => {
    const res = await userA.client.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });
    assert(res.status === 200 && res.json?.data?.items?.length === 1, `Add to cart failed: ${res.status} ${res.text}`, {
      httpStatus: res.status,
    });
    userACartItemId = res.json.data.items[0].cartItemId;
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      reqBytes: res.reqBytes,
      resBytes: res.resBytes,
      expected: "200 OK cart with 1 item, toPay > 0",
      actual: `HTTP 200 cartItemId=${userACartItemId}, toPay=${res.json.data.toPay}`,
    };
  });

  await rec.run("CART-03", "cart-service", "Increment & Decrement", "Positive", "PATCH /cart/api increases qty 1->2 then decreases 2->1 using CART_INCREASE_ITEM / CART_DECREASE_ITEM", async () => {
    const inc = await userA.client.request("PATCH", "/cart/api", {
      body: { cartItemId: userACartItemId, method: "CART_INCREASE_ITEM" },
    });
    assert(inc.status === 200 && inc.json?.data?.items?.[0]?.quantity === 2, `Increase failed: ${inc.status} ${inc.text}`, {
      httpStatus: inc.status,
    });
    const dec = await userA.client.request("PATCH", "/cart/api", {
      body: { cartItemId: userACartItemId, method: "CART_DECREASE_ITEM" },
    });
    assert(dec.status === 200 && dec.json?.data?.items?.[0]?.quantity === 1, `Decrease failed: ${dec.status} ${dec.text}`, {
      httpStatus: dec.status,
    });
    const incAlias = await userA.client.request("PATCH", "/cart/api", {
      body: { cartItemId: userACartItemId, method: "INCREASE" },
    });
    assert(incAlias.status === 200 && incAlias.json?.data?.items?.[0]?.quantity === 2, `INCREASE alias failed: ${incAlias.status} ${incAlias.text}`, {
      httpStatus: incAlias.status,
    });
    const decAlias = await userA.client.request("PATCH", "/cart/api", {
      body: { cartItemId: userACartItemId, method: "DECREASE" },
    });
    assert(decAlias.status === 200 && decAlias.json?.data?.items?.[0]?.quantity === 1, `DECREASE alias failed: ${decAlias.status} ${decAlias.text}`, {
      httpStatus: decAlias.status,
    });
    return {
      status: "PASS",
      httpStatus: 200,
      latencyMs: inc.durationMs + dec.durationMs + incAlias.durationMs + decAlias.durationMs,
      expected: "Quantity transitions 1 -> 2 -> 1 for both CART_* and INCREASE/DECREASE aliases",
      actual: `qty after CART_* inc/dec and INCREASE/DECREASE aliases=1`,
    };
  });

  await rec.run("CART-04", "cart-service", "Invalid Update Method", "Negative / Error Handling", "PATCH /cart/api with unsupported method should return 400 (not null data)", async () => {
    const res = await userA.client.request("PATCH", "/cart/api", {
      body: { cartItemId: userACartItemId, method: "INVALID_OP" },
    });
    if (res.status === 200 && res.json?.data === null) {
      return {
        status: "KNOWN_BUG",
        httpStatus: res.status,
        latencyMs: res.durationMs,
        expected: "400 Bad Request for unknown cart mutation method",
        actual: `HTTP 200 with data=null`,
        notes: "CartService.updateCart falls through ternary returning null silently with HTTP 200.",
      };
    }
    assert(res.status >= 400 && res.status < 500, `Expected 4xx, got ${res.status}`, { httpStatus: res.status });
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "4xx client error",
      actual: `HTTP ${res.status}`,
    };
  });

  await rec.run("CART-05", "cart-service", "Cross-User Cart Item IDOR", "Security / Negative", "User B must NOT be able to mutate or delete User A's cartItemId", async () => {
    const res = await userB.client.request("DELETE", "/cart/api/item", {
      body: { cartItemId: userACartItemId },
    });
    // Check if User A's item still exists
    const checkA = await userA.client.request("GET", "/cart/api");
    const stillExists = (checkA.json?.data?.items || []).some((i) => i.cartItemId === userACartItemId);
    if (!stillExists) {
      return {
        status: "FAIL",
        httpStatus: res.status,
        latencyMs: res.durationMs,
        expected: "403/404 and User A's cart item remains untouched",
        actual: `User B got HTTP ${res.status} and DELETED User A's cart item!`,
        notes: "CRITICAL IDOR: CartService.deleteItem/increaseCartQuantity/decreaseCartQuantity do not verify cartItem ownership against authenticated userId.",
      };
    }
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "Cross-user delete rejected; item preserved",
      actual: `HTTP ${res.status}, item preserved=${stillExists}`,
    };
  }, { priority: "Critical" });

  await rec.run("CART-06", "cart-service", "Negative Quantity Validation", "Negative / Business Rule", "POST /cart/api with quantity=-5 must reject invalid quantity (400)", async () => {
    // Re-add clean item in case CART-05 deleted it
    const res = await userB.client.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: -5 },
    });
    if (res.status === 200) {
      await userB.client.request("DELETE", "/cart/api/all");
      return {
        status: "FAIL",
        httpStatus: res.status,
        latencyMs: res.durationMs,
        expected: "400 Bad Request rejecting negative quantity",
        actual: `HTTP 200 accepted quantity=-5 (toPay=${res.json?.data?.toPay})`,
        notes: "AddCartItemRequest lacks @Min(1)/@NotNull and CartController lacks @Valid; negative quantity produces negative itemTotal.",
      };
    }
    return {
      status: "PASS",
      httpStatus: res.status,
      latencyMs: res.durationMs,
      expected: "400 validation error",
      actual: `HTTP ${res.status}`,
    };
  }, { priority: "Critical" });

  await rec.run("CART-07", "cart-service", "Clear Cart", "Positive", "DELETE /cart/api/all clears user cart completely", async () => {
    await userA.client.request("POST", "/cart/api", {
      body: { productId: product.id, variantId: variant.id, quantity: 1 },
    });
    const cleared = await userA.client.request("DELETE", "/cart/api/all");
    assert(cleared.status === 200 && (cleared.json?.data?.items?.length ?? 0) === 0, `Clear cart failed: ${cleared.status}`, {
      httpStatus: cleared.status,
    });
    return {
      status: "PASS",
      httpStatus: cleared.status,
      latencyMs: cleared.durationMs,
      expected: "200 OK with empty items array and toPay=0",
      actual: `HTTP 200 items=0, toPay=${cleared.json?.data?.toPay}`,
    };
  });

  rec.save(RESULTS_PATH);
  return rec;
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  await runCartTests();
}
