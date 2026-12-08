import { describe, expect, it } from 'vitest';

import {
  assertionToJson,
  base64UrlToBuffer,
  bufferToBase64Url,
  toCreationOptions,
  toRequestOptions,
} from './webauthn';

const bytes = (buffer: unknown) => Array.from(new Uint8Array(buffer as ArrayBuffer));

describe('webauthn JSON', () => {
  it('round-trips base64url, including the characters base64 spells differently', () => {
    const raw = new Uint8Array([0, 250, 251, 252, 253, 254, 255, 62, 63]);
    const encoded = bufferToBase64Url(raw);
    expect(encoded).not.toMatch(/[+/=]/);
    expect(bytes(base64UrlToBuffer(encoded))).toEqual(Array.from(raw));
  });

  it('turns every byte field of the server options into bytes and keeps the rest', () => {
    const creation = toCreationOptions({
      publicKey: {
        challenge: 'AQID',
        rp: { id: 'coparents.simonrowe.dev', name: 'CoParent' },
        user: { id: 'BAUG', name: 'a@example.com', displayName: 'a@example.com' },
        excludeCredentials: [{ type: 'public-key', id: 'BwgJ' }],
      },
    }).publicKey!;
    expect(bytes(creation.challenge)).toEqual([1, 2, 3]);
    expect(bytes(creation.user.id)).toEqual([4, 5, 6]);
    expect(bytes(creation.excludeCredentials![0].id)).toEqual([7, 8, 9]);
    expect(creation.rp.id).toBe('coparents.simonrowe.dev');

    const request = toRequestOptions({
      publicKey: { challenge: 'AQID', rpId: 'coparents.simonrowe.dev', allowCredentials: [{ type: 'public-key', id: 'BwgJ' }] },
    }).publicKey!;
    expect(bytes(request.challenge)).toEqual([1, 2, 3]);
    expect(bytes(request.allowCredentials![0].id)).toEqual([7, 8, 9]);
  });

  it('writes an unlock answer in the shape the server parses', () => {
    const buffer = (...values: number[]) => new Uint8Array(values).buffer;
    const credential = {
      type: 'public-key',
      id: 'AQ',
      rawId: buffer(1),
      getClientExtensionResults: () => ({}),
      response: {
        clientDataJSON: buffer(2),
        authenticatorData: buffer(3),
        signature: buffer(4),
        userHandle: null,
      },
    } as unknown as PublicKeyCredential;

    expect(JSON.parse(assertionToJson(credential))).toEqual({
      type: 'public-key',
      id: 'AQ',
      rawId: 'AQ',
      clientExtensionResults: {},
      response: { clientDataJSON: 'Ag', authenticatorData: 'Aw', signature: 'BA' },
    });
  });
});
