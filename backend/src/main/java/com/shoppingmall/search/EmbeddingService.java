package com.shoppingmall.search;

import java.nio.file.Files;
import java.nio.file.Path;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import dev.langchain4j.model.embedding.onnx.OnnxEmbeddingModel;
import dev.langchain4j.model.embedding.onnx.PoolingMode;

/**
 * 글 → 임베딩 벡터(e5-small 384개, e5-base 768개)(◆ 2026-12-24, 요금 없음).
 * 모델 multilingual-e5(small 또는 base, 한국어 포함 100개 언어)을 ONNX Runtime으로 이 서버 JVM 안에서 돌림 → 바깥 API를 부르지 않고 손님 글도 밖으로 안 나감.
 * 모델 파일(model.onnx·tokenizer.json)은 저장소에 없음: 폴더를 EMBEDDING_MODEL_DIR로 알려 줘야 켜짐. 없으면 꺼짐(검색은 낱말 검색으로 대신함).
 * e5 규칙: 묻는 말은 "query: ", 긴 문서는 "passage: "를 앞에 붙임. FAQ는 질문끼리 비교라 둘 다 "query: "(대칭). 평균 풀링(MEAN), 결과는 길이 1로 정규화됨.
 */
@Component
public class EmbeddingService {

    private static final Logger log = LoggerFactory.getLogger(EmbeddingService.class);
    /** 모델 이름 = 모델 폴더 이름(예: multilingual-e5-small, multilingual-e5-base). 저장한 벡터가 어느 모델 것인지 가름 */
    private final String modelName;
    private final OnnxEmbeddingModel model;

    /** 모델 폴더(search.embedding.model-dir)에 model.onnx·tokenizer.json이 있으면 모델을 올리고, 없으면 꺼진 채로 둠. 모델 이름은 폴더 이름 */
    public EmbeddingService(@Value("${search.embedding.model-dir:}") String dir) {
        OnnxEmbeddingModel m = null;
        this.modelName = dir == null || dir.isBlank() ? "" : Path.of(dir).getFileName().toString();
        if (dir != null && !dir.isBlank()) {
            Path onnx = Path.of(dir, "model.onnx"), tok = Path.of(dir, "tokenizer.json");
            if (Files.isReadable(onnx) && Files.isReadable(tok)) {
                long t = System.currentTimeMillis();
                m = new OnnxEmbeddingModel(onnx, tok, PoolingMode.MEAN);
                log.info("임베딩 모델 {}을(를) 올림({}ms): {}", modelName, System.currentTimeMillis() - t, dir);
            } else {
                log.warn("임베딩 모델 파일이 없어 유사 검색을 끕니다(낱말 검색으로 대신): {}/model.onnx, tokenizer.json", dir);
            }
        }
        this.model = m;
    }

    /** 지금 쓰는 모델 이름(꺼져 있으면 빈 글자) */
    public String modelName() {
        return modelName;
    }

    /** 임베딩 모델이 켜져 있는지(모델 파일을 올렸는지) */
    public boolean on() {
        return model != null;
    }

    /** 찾을 대상 글(FAQ)의 벡터 */
    public float[] passage(String text) {
        return embed("passage: " + text);
    }

    /** 손님이 묻는 말의 벡터 */
    public float[] query(String text) {
        return embed("query: " + text);
    }

    /** 글을 모델에 넣어 벡터를 돌려줌. 모델이 꺼져 있으면 오류 */
    protected float[] embed(String text) {
        if (model == null) throw new IllegalStateException("임베딩 모델이 꺼져 있습니다");
        return model.embed(text).content().vector();
    }
}
