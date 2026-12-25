package com.shoppingmall.order.service;

import java.time.LocalDateTime;
import java.util.*;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.shoppingmall.common.crypto.CryptoService;
import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.product.service.Pricing.Price;
import com.shoppingmall.product.service.VariantLookup;
import com.shoppingmall.product.service.VariantLookup.VariantInfo;

import lombok.RequiredArgsConstructor;

/**
 * 장바구니(cart, cart_item). 규칙 번호는 주문 설계의 무결성 조건.
 * - 회원 1개, 비회원은 브라우저 쿠키마다 1개(조건 1·2). 쿠키 값은 해시만 저장
 * - 같은 단품은 한 줄, 다시 담으면 수량을 더함(조건 4), 옵션을 바꿔 겹치면 합침(조건 6)
 * - 담을 때 재고·최대 구매 수량 검사, 같은 상품 줄을 더해서(조건 7)
 * - 살 수 없게 된 상품도 줄은 남김(조건 8)
 * - 바꾸는 일은 장바구니 줄을 먼저 잠가 차례로 함(겹쳐 담으면 500이 나던 것, 2026-12-21). 잠근 뒤 새 값을 읽도록 READ COMMITTED
 * - 비회원 장바구니 만료 = 마지막으로 담거나 바꾼 때 + 주문정책 보관 일수(조건 83)
 */
@Service
@RequiredArgsConstructor
public class CartService {

    private final JdbcTemplate jdbc;
    private final CryptoService crypto;
    private final VariantLookup variants;
    private final OrderPolicies policies;

    /** 장바구니 주인: 회원번호 또는 비회원 쿠키 값(둘 중 하나) */
    public record Owner(Long memberId, String guestToken) {
        /** 회원번호가 없으면 비회원 장바구니(true) */
        public boolean guest() {
            return memberId == null;
        }
    }

    /** 장바구니 화면의 한 줄: 상품·옵션·이미지·수량·가격·줄 금액, 지금 살 수 없으면 그 이유(unavailableReason) */
    public record Line(long cartItemId, long productVariantId, long productId, String productName, String colorName,
                       String sizeName, String imageUrl, int quantity, Price price, Integer lineAmount,
                       String unavailableReason) {
    }

    /** 장바구니 화면 응답: 줄 목록과 지금 주문할 수 있는 줄의 상품금액 합 */
    public record CartView(List<Line> lines, int orderableProductAmount) {
    }

    /** 비회원 쿠키 값을 HMAC 해시로 바꿈(DB에는 이 해시만 저장) */
    public String guestTokenHash(String token) {
        return crypto.hmac("cart:" + token);
    }

    // ───────── 보기 ─────────

    /** 장바구니 보기: 줄마다 지금 가격·재고·최대 구매 수량을 확인해 살 수 없는 이유를 붙이고, 살 수 있는 줄의 금액 합을 함께 돌려줌 */
    @Transactional(readOnly = true)
    public CartView view(Owner owner) {
        Long cartId = findCart(owner);
        if (cartId == null) return new CartView(List.of(), 0);
        LocalDateTime now = LocalDateTime.now();
        List<long[]> rows = items(cartId);
        Map<Long, VariantInfo> info = variants.find(rows.stream().map(r -> r[1]).toList(), now);
        Map<Long, Integer> productQty = new HashMap<>();
        for (long[] r : rows) productQty.merge(info.get(r[1]).productId(), (int) r[2], Integer::sum);
        Map<Long, Integer> bought = owner.guest() ? Map.of() : variants.memberBought(owner.memberId(), productQty.keySet());

        List<Line> lines = new ArrayList<>();
        int total = 0;
        for (long[] r : rows) {
            VariantInfo v = info.get(r[1]);
            int qty = (int) r[2];
            String reason = v.unavailableReason();
            if (reason == null && qty > v.sellable()) reason = "NOT_ENOUGH_STOCK";
            if (reason == null && overMax(v, productQty.get(v.productId()), bought)) reason = "OVER_MAX_PURCHASE";
            Integer amount = v.price() == null ? null : v.price().salePrice() * qty;
            if (reason == null) total += amount;
            lines.add(new Line(r[0], v.productVariantId(), v.productId(), v.productName(), v.colorName(), v.sizeName(),
                    v.imageUrl(), qty, v.price(), amount, reason));
        }
        return new CartView(lines, total);
    }

    /** 같은 상품의 담은 수량 + 회원이 이미 산 수량이 최대 구매 수량을 넘는지 확인 */
    static boolean overMax(VariantInfo v, int qtyOfProduct, Map<Long, Integer> bought) {
        return v.maxPurchaseQuantity() != null
                && qtyOfProduct + bought.getOrDefault(v.productId(), 0) > v.maxPurchaseQuantity();
    }

    // ───────── 담기·바꾸기·빼기 ─────────

    /** 장바구니에 단품 담기: 이미 담긴 단품이면 수량을 더하고(조건 4), 없으면 새 줄. 담기 전에 재고·최대 구매 수량을 검사 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void add(Owner owner, long variantId, int quantity) {
        checkQuantity(quantity);
        long cartId = cartForWrite(owner);
        Integer had = jdbc.query("SELECT cart_quantity FROM cart_item WHERE cart_id = ? AND product_variant_id = ? FOR UPDATE",
                (rs, i) -> rs.getInt(1), cartId, variantId).stream().findFirst().orElse(null);
        int newQty = (had == null ? 0 : had) + quantity;
        checkCanHold(owner, cartId, variantId, newQty, null);
        if (had == null)
            jdbc.update("INSERT INTO cart_item (cart_id, product_variant_id, cart_quantity) VALUES (?,?,?)", cartId, variantId, newQty);
        else
            jdbc.update("UPDATE cart_item SET cart_quantity = ?, updated_at = NOW() WHERE cart_id = ? AND product_variant_id = ?",
                    newQty, cartId, variantId);
        touch(owner, cartId);
    }

    /** 장바구니 줄의 수량 바꾸기: 1개 이상인지, 재고·최대 구매 수량 안인지 검사한 뒤 저장 */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void changeQuantity(Owner owner, long cartItemId, int quantity) {
        checkQuantity(quantity);
        long cartId = cartForWrite(owner);
        long variantId = itemVariant(cartId, cartItemId);
        checkCanHold(owner, cartId, variantId, quantity, cartItemId);
        jdbc.update("UPDATE cart_item SET cart_quantity = ?, updated_at = NOW() WHERE cart_item_id = ?", quantity, cartItemId);
        touch(owner, cartId);
    }

    /** 옵션(색상·사이즈) 변경: 다른 단품으로 바꾼다. 이미 담긴 단품이면 한 줄로 합친다(조건 6) */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void changeOption(Owner owner, long cartItemId, long newVariantId) {
        long cartId = cartForWrite(owner);
        long oldVariant = itemVariant(cartId, cartItemId);
        if (oldVariant == newVariantId) return;
        Long sameProduct = jdbc.queryForObject("SELECT COUNT(*) FROM product_variant a JOIN product_variant b "
                + "ON a.product_id = b.product_id WHERE a.product_variant_id = ? AND b.product_variant_id = ?", Long.class,
                oldVariant, newVariantId);
        if (sameProduct == null || sameProduct == 0) throw ApiException.badRequest("INVALID_OPTION", "같은 상품의 옵션만 고를 수 있습니다");
        int qty = jdbc.queryForObject("SELECT cart_quantity FROM cart_item WHERE cart_item_id = ?", Integer.class, cartItemId);
        Long other = jdbc.query("SELECT cart_item_id FROM cart_item WHERE cart_id = ? AND product_variant_id = ?",
                (rs, i) -> rs.getLong(1), cartId, newVariantId).stream().findFirst().orElse(null);
        if (other == null) {
            checkCanHold(owner, cartId, newVariantId, qty, cartItemId);
            jdbc.update("UPDATE cart_item SET product_variant_id = ?, updated_at = NOW() WHERE cart_item_id = ?", newVariantId, cartItemId);
        } else {
            int merged = qty + jdbc.queryForObject("SELECT cart_quantity FROM cart_item WHERE cart_item_id = ?", Integer.class, other);
            checkCanHold(owner, cartId, newVariantId, merged, cartItemId);
            jdbc.update("DELETE FROM cart_item WHERE cart_item_id = ?", cartItemId);
            jdbc.update("UPDATE cart_item SET cart_quantity = ?, updated_at = NOW() WHERE cart_item_id = ?", merged, other);
        }
        touch(owner, cartId);
    }

    /** 장바구니 줄 하나 빼기(내 장바구니의 줄인지 먼저 확인) */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void remove(Owner owner, long cartItemId) {
        long cartId = cartForWrite(owner);
        itemVariant(cartId, cartItemId);
        jdbc.update("DELETE FROM cart_item WHERE cart_item_id = ?", cartItemId);
        touch(owner, cartId);
    }

    // ───────── 로그인 때 합치기(조건 9) ─────────

    /**
     * 비회원 장바구니를 회원 장바구니에 합치고 비회원 것은 지운다. 한 트랜잭션.
     * 합친 수량이 재고나 최대 구매 수량을 넘어도 수량은 그대로 두고 주문할 때 막는다(D118).
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void mergeOnLogin(long memberId, String guestToken) {
        if (guestToken == null) return;
        Long guestCart = jdbc.query("SELECT cart_id FROM cart WHERE guest_token_hash = ? FOR UPDATE",
                (rs, i) -> rs.getLong(1), guestTokenHash(guestToken)).stream().findFirst().orElse(null);
        if (guestCart == null) return;
        long memberCart = cartForWrite(new Owner(memberId, null));
        for (long[] r : items(guestCart)) {
            int n = jdbc.update("UPDATE cart_item SET cart_quantity = cart_quantity + ?, updated_at = NOW() "
                    + "WHERE cart_id = ? AND product_variant_id = ?", r[2], memberCart, r[1]);
            if (n == 0)
                jdbc.update("INSERT INTO cart_item (cart_id, product_variant_id, cart_quantity) VALUES (?,?,?)", memberCart, r[1], r[2]);
        }
        jdbc.update("DELETE FROM cart_item WHERE cart_id = ?", guestCart);
        jdbc.update("DELETE FROM cart WHERE cart_id = ?", guestCart);
    }

    // ───────── 안쪽 ─────────

    /** 수량이 1개 이상인지 검사 */
    private void checkQuantity(int q) {
        if (q < 1) throw ApiException.badRequest("INVALID_QUANTITY", "수량은 1개 이상이어야 합니다");
    }

    /** 이 단품을 newQty개 담아도 되는지: 지금 살 수 있고, 재고 안이고, 같은 상품 줄을 더해 최대 구매 수량 안(조건 7) */
    private void checkCanHold(Owner owner, long cartId, long variantId, int newQty, Long exceptItemId) {
        VariantInfo v = variants.find(List.of(variantId), LocalDateTime.now()).get(variantId);
        if (v == null) throw ApiException.notFound("VARIANT_NOT_FOUND", "옵션을 찾을 수 없습니다");
        if (v.unavailableReason() != null)
            throw ApiException.conflict(v.unavailableReason(), switch (v.unavailableReason()) {
                case "SOLD_OUT" -> "품절된 옵션입니다";
                case "VARIANT_SALE_STOPPED" -> "판매를 멈춘 옵션입니다";
                default -> "지금 구매할 수 없는 상품입니다";
            });
        if (newQty > v.sellable()) throw ApiException.conflict("NOT_ENOUGH_STOCK", "남은 수량은 " + v.sellable() + "개입니다");
        if (v.maxPurchaseQuantity() != null) {
            Integer others = jdbc.queryForObject("SELECT COALESCE(SUM(ci.cart_quantity),0) FROM cart_item ci "
                    + "JOIN product_variant pv ON pv.product_variant_id = ci.product_variant_id "
                    + "WHERE ci.cart_id = ? AND pv.product_id = ? AND ci.product_variant_id <> ? AND ci.cart_item_id <> ?",
                    Integer.class, cartId, v.productId(), variantId, exceptItemId == null ? -1 : exceptItemId);
            Map<Long, Integer> bought = owner.guest() ? Map.of() : variants.memberBought(owner.memberId(), List.of(v.productId()));
            if (overMax(v, newQty + others, bought))
                throw ApiException.conflict("OVER_MAX_PURCHASE", "이 상품은 1인 " + v.maxPurchaseQuantity() + "개까지 살 수 있습니다");
        }
    }

    /** 잠그지 않고 주인의 장바구니 번호를 찾음(없으면 null) */
    private Long findCart(Owner owner) {
        return findCart(owner, "");
    }

    /** 주인의 장바구니 번호를 찾음. 비회원은 만료되지 않은 것만. lock에 " FOR UPDATE"를 주면 잠금 */
    private Long findCart(Owner owner, String lock) {
        return owner.guest()
                ? (owner.guestToken() == null ? null : jdbc.query("SELECT cart_id FROM cart WHERE guest_token_hash = ? "
                        + "AND expires_at > NOW()" + lock, (rs, i) -> rs.getLong(1), guestTokenHash(owner.guestToken())).stream().findFirst().orElse(null))
                : jdbc.query("SELECT cart_id FROM cart WHERE member_id = ?" + lock, (rs, i) -> rs.getLong(1), owner.memberId())
                        .stream().findFirst().orElse(null);
    }

    /** 바꿀 장바구니 번호를 잠가서 돌려줌. 비회원 장바구니가 만료됐으면 지우고, 없으면 새로 만듦 */
    private long cartForWrite(Owner owner) {
        if (owner.guest() && owner.guestToken() == null) throw new IllegalStateException("비회원 쿠키가 없습니다");
        // 만료됐지만 아직 정리 작업이 지우지 않은 비회원 장바구니는 지우고 새로 만든다(조건 11)
        if (owner.guest()) {
            String h = guestTokenHash(owner.guestToken());
            // 줄부터 잠금: 지우는 문장이 먼저 읽기 잠금을 잡으면 겹친 요청끼리 서로 막힘
            boolean expired = jdbc.query("SELECT expires_at <= NOW() FROM cart WHERE guest_token_hash = ? FOR UPDATE", (rs, i) -> rs.getBoolean(1), h)
                    .stream().findFirst().orElse(false);
            if (expired) {
                jdbc.update("DELETE ci FROM cart_item ci JOIN cart c ON c.cart_id = ci.cart_id WHERE c.guest_token_hash = ?", h);
                jdbc.update("DELETE FROM cart WHERE guest_token_hash = ?", h);
            }
        }
        Long id = findCart(owner, " FOR UPDATE");
        if (id != null) return id;
        // 처음 담기가 겹쳐도 하나만 생김(고유 제약에 걸리면 이미 있는 것을 씀)
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if (owner.guest())
            jdbc.update("INSERT INTO cart (guest_token_hash, expires_at, created_at, updated_at) VALUES (?,?,?,?) ON DUPLICATE KEY UPDATE updated_at = VALUES(updated_at)",
                    guestTokenHash(owner.guestToken()), now.plusDays(policies.guestCartKeepDays(now)), now, now);
        else
            jdbc.update("INSERT INTO cart (member_id, created_at, updated_at) VALUES (?,?,?) ON DUPLICATE KEY UPDATE updated_at = VALUES(updated_at)", owner.memberId(), now, now);
        return findCart(owner, " FOR UPDATE");
    }

    /** 담거나 바꿀 때마다 비회원 장바구니의 만료일시를 다시 계산(cart.expires_at) */
    private void touch(Owner owner, long cartId) {
        LocalDateTime now = LocalDateTime.now().withNano(0);
        if (owner.guest())
            jdbc.update("UPDATE cart SET expires_at = ?, updated_at = ? WHERE cart_id = ?",
                    now.plusDays(policies.guestCartKeepDays(now)), now, cartId);
        else jdbc.update("UPDATE cart SET updated_at = ? WHERE cart_id = ?", now, cartId);
    }

    /** 장바구니 줄이 이 장바구니 것인지 확인하고 잠근 뒤 그 줄의 단품 번호를 돌려줌. 없으면 CART_ITEM_NOT_FOUND 오류 */
    private long itemVariant(long cartId, long cartItemId) {
        return jdbc.query("SELECT product_variant_id FROM cart_item WHERE cart_item_id = ? AND cart_id = ? FOR UPDATE",
                (rs, i) -> rs.getLong(1), cartItemId, cartId).stream().findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "CART_ITEM_NOT_FOUND", "장바구니 상품을 찾을 수 없습니다"));
    }

    /** {cart_item_id, product_variant_id, cart_quantity} 담은 순서대로 */
    private List<long[]> items(long cartId) {
        return jdbc.query("SELECT cart_item_id, product_variant_id, cart_quantity FROM cart_item WHERE cart_id = ? "
                + "ORDER BY cart_item_id", (rs, i) -> new long[]{rs.getLong(1), rs.getLong(2), rs.getLong(3)}, cartId);
    }
}
