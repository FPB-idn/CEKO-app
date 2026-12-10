// Password hashing and verification compatible with Android's PasswordHasher.kt
// Format: v1$PBKDF2WithHmacSHA256$65536$<base64_salt>$<base64_hash>

const ITERATIONS = 65_536;
const KEY_LENGTH_BITS = 256;
const SALT_BYTES = 16;

function getSubtleCrypto() {
  const c = globalThis.crypto;
  if (!c || !c.subtle) {
    throw new Error("Web Crypto API tidak tersedia di browser ini (wajib HTTPS).");
  }
  return c;
}

function bytesToBase64(bytes) {
  let binary = "";
  for (let i = 0; i < bytes.length; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary);
}

function base64ToBytes(b64) {
  const clean = String(b64 || "").trim();
  const binary = atob(clean);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    out[i] = binary.charCodeAt(i);
  }
  return out;
}

function constantTimeEquals(a, b) {
  if (!(a instanceof Uint8Array) || !(b instanceof Uint8Array) || a.length !== b.length) {
    return false;
  }
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a[i] ^ b[i];
  }
  return diff === 0;
}

function mapAlgorithmToWebCrypto(androidAlgo) {
  const upper = String(androidAlgo || "").toUpperCase();
  if (upper.includes("SHA256")) return "SHA-256";
  if (upper.includes("SHA512")) return "SHA-512";
  if (upper.includes("SHA1")) return "SHA-1";
  return "SHA-256";
}

async function derivePbkdf2Bits(password, saltBytes, iterations, hashName, bitLength) {
  const cryptoApi = getSubtleCrypto();
  const encoder = new TextEncoder();
  const baseKey = await cryptoApi.subtle.importKey(
    "raw",
    encoder.encode(password),
    "PBKDF2",
    false,
    ["deriveBits"]
  );
  const bits = await cryptoApi.subtle.deriveBits(
    {
      name: "PBKDF2",
      salt: saltBytes,
      iterations,
      hash: hashName
    },
    baseKey,
    bitLength
  );
  return new Uint8Array(bits);
}

export async function hashPassword(password) {
  const cryptoApi = getSubtleCrypto();
  const salt = new Uint8Array(SALT_BYTES);
  cryptoApi.getRandomValues(salt);
  const derived = await derivePbkdf2Bits(password, salt, ITERATIONS, "SHA-256", KEY_LENGTH_BITS);
  return `v1$PBKDF2WithHmacSHA256$${ITERATIONS}$${bytesToBase64(salt)}$${bytesToBase64(derived)}`;
}

export async function verifyPassword(password, storedHash) {
  if (!password || !storedHash) return false;
  const parts = String(storedHash).trim().split("$");
  if (parts.length !== 5 || parts[0] !== "v1") return false;

  const algorithm = parts[1];
  const iterations = Number.parseInt(parts[2], 10);
  if (!Number.isFinite(iterations) || iterations < 1 || iterations > 1_000_000) {
    return false;
  }

  let salt;
  let expected;
  try {
    salt = base64ToBytes(parts[3]);
    expected = base64ToBytes(parts[4]);
  } catch {
    return false;
  }
  if (expected.length === 0) return false;

  const hashName = mapAlgorithmToWebCrypto(algorithm);
  try {
    const actual = await derivePbkdf2Bits(password, salt, iterations, hashName, expected.length * 8);
    return constantTimeEquals(expected, actual);
  } catch {
    return false;
  }
}
