package com.bancocordillera.transferencias.infrastructure.adapter.out.persistence;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class EncryptedStringConverterTests {
    @Test
    void perfilSpringProdSinClaveImpideInicializacion() {
        MockEnvironment environment=new MockEnvironment();
        environment.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class,()->new EncryptedStringConverter(environment).validateConfiguration());
    }

    @Test
    void rechazaClaveConLongitudIncorrecta() {
        MockEnvironment environment=new MockEnvironment()
                .withProperty("FIELD_ENCRYPTION_KEY",Base64.getEncoder().encodeToString(new byte[16]));
        assertThrows(IllegalStateException.class,()->new EncryptedStringConverter(environment).validateConfiguration());
    }

    @Test
    void nonceAleatorioYAutenticacionDetectanAlteracion() {
        MockEnvironment environment=new MockEnvironment()
                .withProperty("FIELD_ENCRYPTION_KEY",Base64.getEncoder().encodeToString(new byte[32]));
        var converter=new EncryptedStringConverter(environment);
        String first=converter.convertToDatabaseColumn("Beneficiario");
        assertNotEquals(first,converter.convertToDatabaseColumn("Beneficiario"));
        byte[] bytes=Base64.getDecoder().decode(first);
        bytes[bytes.length-1]^=1;
        assertThrows(IllegalStateException.class,()->converter.convertToEntityAttribute(Base64.getEncoder().encodeToString(bytes)));
    }
}
