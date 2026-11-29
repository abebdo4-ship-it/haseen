package io.github.muntashirakon.adb;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

/**
 * Haseen checks: the vendored pure-Java SPAKE2 and the BouncyCastle HKDF / AES-GCM of pairing agree on both
 * ends with the same code, and fail with a different one, as adbd's pairing would.
 */
public class PairingRoundTripTest {
    private static final byte[] PAYLOAD = "peer info".getBytes(StandardCharsets.UTF_8);

    @Test
    public void sameCodeDerivesTheSameKey() {
        PairingAuthCtx client = PairingAuthCtx.createAlice("123456".getBytes(StandardCharsets.UTF_8));
        PairingAuthCtx device = PairingAuthCtx.createBob("123456".getBytes(StandardCharsets.UTF_8));
        assertNotNull(client);
        assertNotNull(device);
        assertTrue(client.initCipher(device.getMsg()));
        assertTrue(device.initCipher(client.getMsg()));
        byte[] sealed = client.encrypt(PAYLOAD);
        assertNotNull(sealed);
        assertArrayEquals(PAYLOAD, device.decrypt(sealed));
    }

    @Test
    public void wrongCodeCannotDecrypt() {
        PairingAuthCtx client = PairingAuthCtx.createAlice("123456".getBytes(StandardCharsets.UTF_8));
        PairingAuthCtx device = PairingAuthCtx.createBob("654321".getBytes(StandardCharsets.UTF_8));
        assertTrue(client.initCipher(device.getMsg()));
        assertTrue(device.initCipher(client.getMsg()));
        byte[] sealed = client.encrypt(PAYLOAD);
        byte[] opened = device.decrypt(sealed);
        assertFalse(opened != null && java.util.Arrays.equals(opened, PAYLOAD));
    }
}
