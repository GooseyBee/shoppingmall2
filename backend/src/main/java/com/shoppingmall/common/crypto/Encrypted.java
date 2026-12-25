package com.shoppingmall.common.crypto;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;

import org.springframework.stereotype.Component;

/** 엔티티 칸에 @Convert(converter = Encrypted.class)를 붙이면 저장할 때 암호화, 읽을 때 복호화한다. */
@Component
@Converter
public class Encrypted implements AttributeConverter<String, String> {

    private final CryptoService crypto;

    /** 암호화·복호화에 쓸 CryptoService를 받는다 */
    public Encrypted(CryptoService crypto) {
        this.crypto = crypto;
    }

    /** DB에 저장하기 전에 값을 암호화한다 */
    @Override
    public String convertToDatabaseColumn(String plain) {
        return crypto.encrypt(plain);
    }

    /** DB에서 읽은 값을 복호화한다 */
    @Override
    public String convertToEntityAttribute(String stored) {
        return crypto.decrypt(stored);
    }
}
