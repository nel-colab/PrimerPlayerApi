package cl.primerplayer.concursos.infrastructure;

import java.nio.ByteBuffer;
import java.util.HexFormat;

import cl.primerplayer.concursos.domain.Huellas;
import cl.primerplayer.concursos.domain.RedDrand;
import supranational.blst.BLST_ERROR;
import supranational.blst.P1_Affine;
import supranational.blst.P2_Affine;

/**
 * Comprueba que un número salió de la red drand quicknet: firma BLS12-381 (esquema {@code bls-unchained-g1-rfc9380},
 * firma en G1 y clave en G2) sobre SHA-256(ronda en 8 bytes big-endian), y número = SHA-256(firma).
 */
final class FirmaDrand {

    private static final String DST = "BLS_SIG_BLS12381G1_XMD:SHA-256_SSWU_RO_NUL_";
    private static final HexFormat HEX = HexFormat.of();

    private FirmaDrand() {}

    static boolean valida(long ronda, String numero, String firma) {
        if (numero == null || firma == null || !firma.matches("[0-9a-f]{96}")
                || !Huellas.sha256(HEX.parseHex(firma)).equals(numero)) {
            return false;
        }
        byte[] mensaje = HEX.parseHex(Huellas.sha256(ByteBuffer.allocate(Long.BYTES).putLong(ronda).array()));
        try {
            P1_Affine punto = new P1_Affine(HEX.parseHex(firma));
            P2_Affine clave = new P2_Affine(HEX.parseHex(RedDrand.CLAVE_PUBLICA));
            return punto.in_group() && punto.core_verify(clave, true, mensaje, DST) == BLST_ERROR.BLST_SUCCESS;
        } catch (RuntimeException e) {   // no es un punto de la curva
            return false;
        }
    }
}
