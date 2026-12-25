package com.shoppingmall.product.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.shoppingmall.common.web.ApiException;

/**
 * 상품 이미지 파일 저장(5-9 ★1 A): 관리자가 올린 파일을 서버 폴더에 두고 /images/product/파일이름 주소를 돌려준다.
 * 실제 운영 저장소는 배포 때 정함. 파일 앞부분으로 JPEG·PNG·GIF·WebP인지 확인하고, 이름은 새로 지어 붙인다(◆).
 * 상품 이미지 줄을 지워도 파일은 지우지 않는다(◆, 이미 나간 주소가 깨지지 않게).
 */
@Service
public class ProductImageStore {

    public static final String URL_PREFIX = "/images/product/";
    private final Path dir;

    /** 이미지를 둘 폴더(설정 product.image-dir, 기본 uploads/product)를 절대 경로로 정해 둠 */
    public ProductImageStore(@Value("${product.image-dir:uploads/product}") String dir) {
        this.dir = Path.of(dir).toAbsolutePath().normalize();
    }

    /** 이미지를 두는 폴더 경로 */
    public Path dir() {
        return dir;
    }

    /** 올린 이미지 파일을 검사(빈 파일·JPEG/PNG/GIF/WebP가 아님은 막음)하고 새 이름으로 폴더에 저장한 뒤 /images/product/새이름 주소를 돌려줌 */
    public String save(MultipartFile file) {
        if (file == null || file.isEmpty()) throw ApiException.badRequest("NO_IMAGE_FILE", "이미지 파일을 골라 주세요");
        byte[] head = new byte[12];
        int n;
        try (InputStream in = file.getInputStream()) {
            n = in.readNBytes(head, 0, head.length);
        } catch (IOException e) {
            throw ApiException.badRequest("IMAGE_READ_FAILED", "이미지 파일을 읽지 못했습니다");
        }
        String ext = type(Arrays.copyOf(head, n));
        if (ext == null) throw ApiException.badRequest("INVALID_IMAGE_FILE", "JPG·PNG·GIF·WebP 이미지만 올릴 수 있습니다");
        String name = UUID.randomUUID() + "." + ext;
        try {
            Files.createDirectories(dir);
            file.transferTo(dir.resolve(name));
        } catch (IOException e) {
            throw new IllegalStateException("이미지 파일을 저장하지 못했습니다: " + dir, e);
        }
        return URL_PREFIX + name;
    }

    /** 파일 앞부분 바이트로 이미지 종류를 알아내 확장자(jpg·png·gif·webp)를 돌려줌. 모르면 null */
    static String type(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "jpg";
        if (b.length >= 8 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "png";
        if (b.length >= 6 && b[0] == 'G' && b[1] == 'I' && b[2] == 'F' && b[3] == '8') return "gif";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F' && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "webp";
        return null;
    }

    /** 올린 파일을 /images/product/** 주소로 내보냄 */
    @Configuration
    static class Web implements WebMvcConfigurer {
        private final ProductImageStore store;

        /** 이미지 폴더를 알기 위해 ProductImageStore를 받아 둠 */
        Web(ProductImageStore store) {
            this.store = store;
        }

        /** /images/product/** 주소를 이미지 폴더의 파일로 연결함 */
        @Override
        public void addResourceHandlers(ResourceHandlerRegistry r) {
            r.addResourceHandler(URL_PREFIX + "**").addResourceLocations(store.dir().toUri().toString() + "/");
        }
    }
}
