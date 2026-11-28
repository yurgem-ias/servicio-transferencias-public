package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Base64;

@Converter
public class EncryptedStringConverter implements AttributeConverter<String, String> {
    private static final byte[] DEV_KEY = "local-dev-key-change-me-32byte!!".getBytes(java.nio.charset.StandardCharsets.UTF_8);
    private static final SecureRandom RANDOM = new SecureRandom();
    private final org.springframework.core.env.Environment environment;

    public EncryptedStringConverter() {
        this.environment=null;
    }

    public EncryptedStringConverter(org.springframework.core.env.Environment environment) {
        this.environment=environment;
    }

    public void validateConfiguration() {
        key();
    }

    private byte[] key() {
        String configured=environment==null?System.getenv("FIELD_ENCRYPTION_KEY"):environment.getProperty("FIELD_ENCRYPTION_KEY");
        if (configured==null || configured.isBlank()) {
            String profile=System.getenv("SPRING_PROFILES_ACTIVE");
            String appEnvironment=System.getenv("APP_ENV");
            if("prod".equalsIgnoreCase(appEnvironment)||(profile!=null&&profile.toLowerCase().contains("prod"))
                    || (this.environment!=null && this.environment.matchesProfiles("prod")))
                throw new IllegalStateException("FIELD_ENCRYPTION_KEY es obligatorio en producción");
            return DEV_KEY;
        }
        byte[] decoded=Base64.getDecoder().decode(configured);
        if (decoded.length!=32) throw new IllegalStateException("FIELD_ENCRYPTION_KEY debe ser una clave Base64 de 32 bytes");
        return decoded;
    }
    @Override public String convertToDatabaseColumn(String value) {
        if(value==null) return null;
        try {
            byte[] nonce=new byte[12]; RANDOM.nextBytes(nonce);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key(),"AES"),new GCMParameterSpec(128,nonce));
            byte[] encrypted=cipher.doFinal(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(ByteBuffer.allocate(nonce.length+encrypted.length).put(nonce).put(encrypted).array());
        } catch(Exception e) { throw new IllegalStateException("No se pudo cifrar el dato sensible",e); }
    }
    @Override public String convertToEntityAttribute(String value) {
        if(value==null) return null;
        try {
            byte[] payload=Base64.getDecoder().decode(value);
            ByteBuffer buffer=ByteBuffer.wrap(payload); byte[] nonce=new byte[12]; buffer.get(nonce);
            byte[] encrypted=new byte[buffer.remaining()]; buffer.get(encrypted);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key(),"AES"),new GCMParameterSpec(128,nonce));
            return new String(cipher.doFinal(encrypted),java.nio.charset.StandardCharsets.UTF_8);
        } catch(Exception e) { throw new IllegalStateException("No se pudo descifrar el dato sensible",e); }
    }
}
