package com.shoppingmall.admin.service;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.WriterException;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;

/** 글 → QR 그림(SVG data URI). 2단계 인증 비밀값이 들어가므로 외부 QR 사이트를 쓰지 않고 서버에서 그린다 */
final class QrImage {

    /** 도구 모음이라 객체를 만들지 않는다 */
    private QrImage() {
    }

    /** 글(text)을 QR 코드로 만들어 SVG 그림의 data URI("data:image/svg+xml;base64,...")로 돌려준다 */
    static String dataUri(String text) {
        try {
            BitMatrix m = new QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0);
            int n = m.getWidth();
            StringBuilder path = new StringBuilder();
            for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) if (m.get(x, y)) path.append("M").append(x).append(' ').append(y).append("h1v1h-1z");
            String svg = "<svg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 " + n + " " + n + "' shape-rendering='crispEdges'>"
                    + "<rect width='100%' height='100%' fill='#fff'/><path d='" + path + "'/></svg>";
            return "data:image/svg+xml;base64," + Base64.getEncoder().encodeToString(svg.getBytes(StandardCharsets.UTF_8));
        } catch (WriterException e) {
            throw new IllegalStateException(e);
        }
    }
}
