package com.shoppingmall.product.web;

import java.util.List;
import java.util.Locale;

import org.springframework.web.bind.annotation.*;

import com.shoppingmall.common.web.ApiException;
import com.shoppingmall.product.service.ProductQueryService;
import com.shoppingmall.product.service.ProductQueryService.Card;
import com.shoppingmall.product.service.ProductQueryService.Detail;
import com.shoppingmall.product.service.ProductQueryService.Exhibition;
import com.shoppingmall.product.service.ProductQueryService.GroupNode;
import com.shoppingmall.product.service.ProductQueryService.Sort;

import lombok.RequiredArgsConstructor;

/** 손님 상품 화면: 메뉴(카테고리·기획전), 목록, 상세. 로그인 없이 볼 수 있다 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ProductController {

    private final ProductQueryService products;

    /** GET /api/categories: 손님 메뉴에 보일 카테고리 묶음 목록을 돌려준다. */
    @GetMapping("/categories")
    public List<GroupNode> categories() {
        return products.categories();
    }

    /** GET /api/exhibitions: 손님 메뉴에 보일 기획전 목록을 돌려준다. */
    @GetMapping("/exhibitions")
    public List<Exhibition> exhibitions() {
        return products.exhibitions();
    }

    /**
     * 예: /api/display-groups/1/products?sort=new&color=BK&size=M&excludeSoldOut=true
     * sort: display(기본) · new · price_asc · price_desc · popular
     */
    @GetMapping("/display-groups/{displayGroupId}/products")
    public List<Card> list(@PathVariable long displayGroupId,
                           @RequestParam(defaultValue = "display") String sort,
                           @RequestParam(name = "color", required = false) List<String> colors,
                           @RequestParam(name = "size", required = false) List<String> sizes,
                           @RequestParam(defaultValue = "false") boolean excludeSoldOut) {
        Sort s;
        try {
            s = Sort.valueOf(sort.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("INVALID_SORT", "정렬 값이 올바르지 않습니다");
        }
        return products.list(displayGroupId, s, colors == null ? List.of() : colors,
                sizes == null ? List.of() : sizes, excludeSoldOut);
    }

    /** GET /api/products/{productId}: 상품 상세 정보를 돌려준다. */
    @GetMapping("/products/{productId}")
    public Detail detail(@PathVariable long productId) {
        return products.detail(productId);
    }
}
