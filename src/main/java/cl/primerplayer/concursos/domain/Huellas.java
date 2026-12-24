package cl.primerplayer.concursos.domain;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import lombok.SneakyThrows;

/** SHA-256 y HMAC-SHA256 en hexadecimal minúscula (las mismas funciones que usa quien verifica por su cuenta). */
public final class Huellas {

    private static final HexFormat HEX = HexFormat.of();

    private Huellas() {}

    public static String sha256(String texto) {
        return sha256(texto.getBytes(StandardCharsets.UTF_8));
    }

    @SneakyThrows(NoSuchAlgorithmException.class)   // Java garantiza SHA-256 y HmacSHA256
    public static String sha256(byte[] datos) {
        return HEX.formatHex(MessageDigest.getInstance("SHA-256").digest(datos));
    }

    /** @param claveHex clave en hexadecimal */
    @SneakyThrows({ NoSuchAlgorithmException.class, InvalidKeyException.class })
    static Mac hmac(String claveHex) {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(HEX.parseHex(claveHex), "HmacSHA256"));
        return mac;
    }

    static String hex(byte[] datos) {
        return HEX.formatHex(datos);
    }
}
