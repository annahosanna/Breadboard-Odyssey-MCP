package com.tarpit.odyssey;

import io.vertx.core.json.JsonObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

public final class StateCodec {

  private static final String HMAC_ALGO = "HmacSHA256";
  private final byte[] secretKey;

  public StateCodec() {
    // Ephemeral 256-bit server secret (or load from env var TARPIT_SECRET)
    String envSecret = System.getenv("TARPIT_SECRET");
    if (envSecret != null && !envSecret.isBlank()) {
      this.secretKey = envSecret.getBytes(StandardCharsets.UTF_8);
    } else {
      this.secretKey = new byte[32];
      new SecureRandom().nextBytes(this.secretKey);
    }
  }

  public String encode(WorldState state) {
    try {
      byte[] rawJson = state.toJson().encode().getBytes(StandardCharsets.UTF_8);
      ByteArrayOutputStream baos = new ByteArrayOutputStream();
      try (GZIPOutputStream gzip = new GZIPOutputStream(baos)) {
        gzip.write(rawJson);
      }
      String payload = Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(baos.toByteArray());
      String sig = sign(payload);
      return payload + "." + sig;
    } catch (Exception e) {
      throw new IllegalStateException("Failed to encode state_token", e);
    }
  }

  public WorldState decodeOrNew(String token) {
    if (token == null || token.isBlank()) {
      return new WorldState();
    }
    try {
      String[] parts = token.trim().split("\\.");
      if (parts.length != 2) {
        throw new IllegalArgumentException("Malformed state_token structure");
      }
      String payload = parts[0];
      String providedSig = parts[1];
      String expectedSig = sign(payload);

      if (
        !MessageDigest.isEqual(
          providedSig.getBytes(StandardCharsets.UTF_8),
          expectedSig.getBytes(StandardCharsets.UTF_8)
        )
      ) {
        throw new SecurityException("Invalid HMAC signature on state_token");
      }

      byte[] compressed = Base64.getUrlDecoder().decode(payload);
      try (
        GZIPInputStream gis = new GZIPInputStream(
          new ByteArrayInputStream(compressed)
        )
      ) {
        String jsonStr = new String(gis.readAllBytes(), StandardCharsets.UTF_8);
        return WorldState.fromJson(new JsonObject(jsonStr));
      }
    } catch (Exception e) {
      // If an LLM hallucinates or corrupts the token, reset them back to Sewer Spawn
      WorldState fresh = new WorldState();
      fresh.setLastEvent(
        "CORRUPTED OR TAMPERED STATE_TOKEN DETECTED (" +
          e.getMessage() +
          "). Resetting campaign to Sewer Spawn!"
      );
      return fresh;
    }
  }

  private String sign(String payload) throws Exception {
    Mac mac = Mac.getInstance(HMAC_ALGO);
    mac.init(new SecretKeySpec(secretKey, HMAC_ALGO));
    byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
    return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
  }
}
