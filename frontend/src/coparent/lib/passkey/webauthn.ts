/**
 * Turns the server's WebAuthn options (JSON, with base64url for every byte field) into what
 * navigator.credentials expects, and a credential back into JSON. Browsers have
 * PublicKeyCredential.parseCreationOptionsFromJSON for this, but not every iPhone CoParent runs
 * on does yet, so the handful of byte fields are converted here.
 */

type Json = Record<string, unknown>;

export function base64UrlToBuffer(value: string): ArrayBuffer {
  const base64 = value.replace(/-/g, '+').replace(/_/g, '/');
  const padded = base64 + '='.repeat((4 - (base64.length % 4)) % 4);
  const binary = atob(padded);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return bytes.buffer;
}

export function bufferToBase64Url(buffer: ArrayBuffer | ArrayBufferView): string {
  const bytes =
    buffer instanceof ArrayBuffer
      ? new Uint8Array(buffer)
      : new Uint8Array(buffer.buffer, buffer.byteOffset, buffer.byteLength);
  let binary = '';
  bytes.forEach((byte) => {
    binary += String.fromCharCode(byte);
  });
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

function descriptors(list: unknown): PublicKeyCredentialDescriptor[] | undefined {
  if (!Array.isArray(list)) return undefined;
  return list.map((item: Json) => ({
    ...(item as object),
    type: 'public-key',
    id: base64UrlToBuffer(String(item.id)),
  })) as PublicKeyCredentialDescriptor[];
}

/** The server's `{ publicKey: {...} }` for creating a passkey. */
export function toCreationOptions(options: Json): CredentialCreationOptions {
  const publicKey = options.publicKey as Json;
  const user = publicKey.user as Json;
  return {
    publicKey: {
      ...(publicKey as object),
      challenge: base64UrlToBuffer(String(publicKey.challenge)),
      user: { ...(user as object), id: base64UrlToBuffer(String(user.id)) },
      excludeCredentials: descriptors(publicKey.excludeCredentials),
    } as PublicKeyCredentialCreationOptions,
  };
}

/** The server's `{ publicKey: {...} }` for unlocking with a passkey. */
export function toRequestOptions(options: Json): CredentialRequestOptions {
  const publicKey = options.publicKey as Json;
  return {
    publicKey: {
      ...(publicKey as object),
      challenge: base64UrlToBuffer(String(publicKey.challenge)),
      allowCredentials: descriptors(publicKey.allowCredentials),
    } as PublicKeyCredentialRequestOptions,
  };
}

function common(credential: PublicKeyCredential): Json {
  return {
    type: credential.type,
    id: credential.id,
    rawId: bufferToBase64Url(credential.rawId),
    clientExtensionResults: credential.getClientExtensionResults?.() ?? {},
  };
}

/** A newly created passkey, as the server reads it. */
export function registrationToJson(credential: PublicKeyCredential): string {
  const response = credential.response as AuthenticatorAttestationResponse;
  return JSON.stringify({
    ...common(credential),
    response: {
      clientDataJSON: bufferToBase64Url(response.clientDataJSON),
      attestationObject: bufferToBase64Url(response.attestationObject),
      transports: response.getTransports?.() ?? [],
    },
  });
}

/** A passkey's answer to an unlock, as the server reads it. */
export function assertionToJson(credential: PublicKeyCredential): string {
  const response = credential.response as AuthenticatorAssertionResponse;
  return JSON.stringify({
    ...common(credential),
    response: {
      clientDataJSON: bufferToBase64Url(response.clientDataJSON),
      authenticatorData: bufferToBase64Url(response.authenticatorData),
      signature: bufferToBase64Url(response.signature),
      ...(response.userHandle ? { userHandle: bufferToBase64Url(response.userHandle) } : {}),
    },
  });
}

export function passkeysSupported(): boolean {
  return typeof window !== 'undefined' && typeof window.PublicKeyCredential === 'function'
    && typeof navigator.credentials?.create === 'function';
}
