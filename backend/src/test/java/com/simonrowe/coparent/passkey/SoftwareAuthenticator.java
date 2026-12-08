package com.simonrowe.coparent.passkey;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Arrays;
import java.util.Base64;

/**
 * A passkey in a test: answers the server's options the way a phone would, with a real P-256 key,
 * so the tests exercise the library's whole check rather than a mock of it.
 */
final class SoftwareAuthenticator {

  private static final ObjectMapper JSON = new ObjectMapper();
  private static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
  private static final Base64.Decoder D64 = Base64.getUrlDecoder();

  private final KeyPair keys;
  private final byte[] credentialId = new byte[16];
  private final String origin;
  private byte[] userHandle;
  private int counter;
  /** Whether the phone reports that it checked the person (Face ID or PIN). */
  boolean verifyUser = true;

  SoftwareAuthenticator(final String origin) throws GeneralSecurityException {
    final KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
    generator.initialize(new ECGenParameterSpec("secp256r1"));
    this.keys = generator.generateKeyPair();
    new java.security.SecureRandom().nextBytes(credentialId);
    this.origin = origin;
  }

  /** Answers a registration ({@code navigator.credentials.create}). */
  String create(final String ceremonyJson) throws Exception {
    final JsonNode options = JSON.readTree(ceremonyJson).path("options").path("publicKey");
    userHandle = D64.decode(options.path("user").path("id").asText());
    final byte[] clientData = clientData("webauthn.create", options.path("challenge").asText());
    final ByteArrayOutputStream authData = new ByteArrayOutputStream();
    authData.write(rpIdHash(options.path("rp").path("id").asText()));
    authData.write(flags() | 0x40);
    authData.write(ByteBuffer.allocate(4).putInt(counter).array());
    authData.write(new byte[16]);
    authData.write(credentialId.length >> 8);
    authData.write(credentialId.length);
    authData.write(credentialId);
    authData.write(coseKey());
    final byte[] attestation = attestationObject(authData.toByteArray());

    final ObjectNode response = JSON.createObjectNode()
        .put("clientDataJSON", B64.encodeToString(clientData))
        .put("attestationObject", B64.encodeToString(attestation));
    response.putArray("transports").add("internal");
    return credential(response).toString();
  }

  /** Answers an unlock ({@code navigator.credentials.get}). */
  String get(final String ceremonyJson) throws Exception {
    final JsonNode options = JSON.readTree(ceremonyJson).path("options").path("publicKey");
    final byte[] clientData = clientData("webauthn.get", options.path("challenge").asText());
    counter++;
    final byte[] authData = ByteBuffer.allocate(37)
        .put(rpIdHash(options.path("rpId").asText()))
        .put((byte) flags())
        .putInt(counter)
        .array();
    final Signature signer = Signature.getInstance("SHA256withECDSA");
    signer.initSign(keys.getPrivate());
    signer.update(authData);
    signer.update(MessageDigest.getInstance("SHA-256").digest(clientData));

    final ObjectNode response = JSON.createObjectNode()
        .put("clientDataJSON", B64.encodeToString(clientData))
        .put("authenticatorData", B64.encodeToString(authData))
        .put("signature", B64.encodeToString(signer.sign()))
        .put("userHandle", B64.encodeToString(userHandle));
    return credential(response).toString();
  }

  private ObjectNode credential(final ObjectNode response) {
    final ObjectNode credential = JSON.createObjectNode()
        .put("type", "public-key")
        .put("id", B64.encodeToString(credentialId))
        .put("rawId", B64.encodeToString(credentialId));
    credential.set("response", response);
    credential.putObject("clientExtensionResults");
    return credential;
  }

  private int flags() {
    return 0x01 | (verifyUser ? 0x04 : 0);
  }

  private byte[] clientData(final String type, final String challenge) throws Exception {
    final ObjectNode data = JSON.createObjectNode()
        .put("type", type)
        .put("challenge", challenge)
        .put("origin", origin)
        .put("crossOrigin", false);
    return JSON.writeValueAsBytes(data);
  }

  private static byte[] rpIdHash(final String rpId) throws Exception {
    return MessageDigest.getInstance("SHA-256").digest(rpId.getBytes(StandardCharsets.UTF_8));
  }

  /** The public key as COSE: {1: 2 (EC2), 3: -7 (ES256), -1: 1 (P-256), -2: x, -3: y}. */
  private byte[] coseKey() {
    final ECPublicKey key = (ECPublicKey) keys.getPublic();
    final ByteArrayOutputStream cose = new ByteArrayOutputStream();
    cose.writeBytes(new byte[] {(byte) 0xA5, 0x01, 0x02, 0x03, 0x26, 0x20, 0x01, 0x21, 0x58, 0x20});
    cose.writeBytes(unsigned32(key.getW().getAffineX()));
    cose.writeBytes(new byte[] {0x22, 0x58, 0x20});
    cose.writeBytes(unsigned32(key.getW().getAffineY()));
    return cose.toByteArray();
  }

  /** {"fmt": "none", "attStmt": {}, "authData": bytes}, hand-encoded as CBOR. */
  private static byte[] attestationObject(final byte[] authData) {
    final ByteArrayOutputStream cbor = new ByteArrayOutputStream();
    cbor.write(0xA3);
    text(cbor, "fmt");
    text(cbor, "none");
    text(cbor, "attStmt");
    cbor.write(0xA0);
    text(cbor, "authData");
    if (authData.length < 256) {
      cbor.write(0x58);
      cbor.write(authData.length);
    } else {
      cbor.write(0x59);
      cbor.write(authData.length >> 8);
      cbor.write(authData.length & 0xFF);
    }
    cbor.writeBytes(authData);
    return cbor.toByteArray();
  }

  private static void text(final ByteArrayOutputStream cbor, final String value) {
    final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
    cbor.write(0x60 | bytes.length);
    cbor.writeBytes(bytes);
  }

  private static byte[] unsigned32(final BigInteger value) {
    final byte[] raw = value.toByteArray();
    if (raw.length == 32) {
      return raw;
    }
    if (raw.length > 32) {
      return Arrays.copyOfRange(raw, raw.length - 32, raw.length);
    }
    final byte[] padded = new byte[32];
    System.arraycopy(raw, 0, padded, 32 - raw.length, raw.length);
    return padded;
  }
}
