/**
 * Whether this device has signed in to CoParent with a passkey before. It is only a hint, kept
 * so that opening the app goes straight to Face ID instead of the sign-in page: it holds no
 * secret and proves nothing. The passkey itself lives in the phone's keychain, and the server
 * checks it every time.
 */
const KEY = 'coparent.passkey-device';

export function hasPasskeyOnDevice(): boolean {
  try {
    return window.localStorage.getItem(KEY) === '1';
  } catch {
    return false;
  }
}

export function rememberPasskeyOnDevice(): void {
  try {
    window.localStorage.setItem(KEY, '1');
  } catch {
    // Private browsing can refuse storage; the sign-in page still offers the passkey.
  }
}

export function forgetPasskeyOnDevice(): void {
  try {
    window.localStorage.removeItem(KEY);
  } catch {
    // Nothing to forget.
  }
}
