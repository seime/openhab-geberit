# ADR-002: Implement the Secure Handshake with JDK Cryptography Only

## Status

Accepted

## Context

The secure handshake (change `add-secure-session`, Requirements "Secure handshake" and "Session encryption") needs X25519, HKDF-SHA256, AES-CMAC and AES-CTR with a custom counter increment.
The binding targets openHAB 4.1+, which runs on Java 17 (`oh.java.version` = 17 from the parent POM).
`pom.xml` is protected; every new dependency needs explicit approval.

Options:

1. JDK only: X25519 (`KeyPairGenerator`/`KeyAgreement` "X25519", Java 11+), AES-ECB and HmacSHA256 from JCE, plus hand-written HKDF (RFC 5869) and AES-CMAC (RFC 4493).
1. BouncyCastle: provides all primitives, but is an extra bundle that is not guaranteed in every openHAB runtime and would need a `pom.xml` change and embedding.

## Decision

We use option 1.
HKDF and AES-CMAC are implemented in the binding (about 100 lines) and tested with the RFC test vectors.
AES-CTR is implemented on top of AES-ECB because the device increments only bytes 12–15 of the counter block as a big-endian integer, and the key stream position must carry over between messages.
X25519 public keys are converted between the JDK `XECPublicKey` (`BigInteger` u-coordinate) and the 32-byte little-endian wire format.
The code stays within Java 17 language features (records, `instanceof` patterns, switch expressions; no pattern matching in `switch`).

## Consequences

### Positive

- No `pom.xml` change and no runtime dependency.
- The primitives are small and fully covered by standard test vectors.

### Negative

- Own crypto code has to be maintained; mistakes are only caught by the test vectors and the hardware test.
