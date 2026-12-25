package com.shoppingmall.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.Test;

/** 유사 검색의 계산 부분(모델 없이): 코사인, 저장 형식, 가까운 순 고르기 */
class FaqSearchTest {

    /** 코사인 값이 같은 방향이면 1, 직각이면 0, 반대면 -1, 0 벡터면 0이 나와야 함 */
    @Test
    void 코사인은_같은_방향_1_직각_0_반대_마이너스1() {
        assertThat(Vectors.cosine(new float[]{1, 2, 3}, new float[]{2, 4, 6})).isCloseTo(1.0, within(1e-9));
        assertThat(Vectors.cosine(new float[]{1, 0}, new float[]{0, 1})).isCloseTo(0.0, within(1e-9));
        assertThat(Vectors.cosine(new float[]{1, 0}, new float[]{-1, 0})).isCloseTo(-1.0, within(1e-9));
        assertThat(Vectors.cosine(new float[]{0, 0}, new float[]{1, 0})).isEqualTo(0.0);
    }

    /** 벡터를 바이트로 바꿔 저장했다가 다시 읽으면 처음 값과 똑같아야 함 */
    @Test
    void 벡터를_바이트로_저장했다_되읽으면_같음() {
        float[] v = {0.125f, -3.5f, 1e-7f, 42f};
        byte[] b = Vectors.toBytes(v);
        assertThat(b).hasSize(16);
        assertThat(Vectors.fromBytes(b)).containsExactly(v);
    }

    /** 가장 가까운 FAQ를 k개까지 가까운 순으로 고르고, 점수 기준보다 낮은 것은 빼야 함. 지우면 목록에서도 빠짐 */
    @Test
    void 가까운_순으로_k개_점수_기준_아래는_뺌() {
        var idx = new FaqVectorIndex();
        idx.put(1, new float[]{1, 0});
        idx.put(2, new float[]{0.8f, 0.6f});
        idx.put(3, new float[]{0, 1});
        List<FaqVectorIndex.Hit> hits = idx.nearest(new float[]{1, 0.1f}, 2, 0.5);
        assertThat(hits).extracting(FaqVectorIndex.Hit::faqId).containsExactly(1L, 2L);
        assertThat(idx.nearest(new float[]{1, 0}, 5, 0.99)).extracting(FaqVectorIndex.Hit::faqId).containsExactly(1L);
        idx.remove(1);
        assertThat(idx.ids()).containsExactlyInAnyOrder(2L, 3L);
    }

    /** FAQ 글이 한 글자라도 바뀌면 해시가 달라져(64자리) 벡터를 다시 만들게 되는지 확인 */
    @Test
    void 글이_바뀌면_해시가_달라져_다시_만듦() {
        assertThat(FaqSearchService.sha256("배송비는 얼마인가요?")).hasSize(64)
                .isEqualTo(FaqSearchService.sha256("배송비는 얼마인가요?"))
                .isNotEqualTo(FaqSearchService.sha256("배송비는 얼마인가요"));
    }
}
