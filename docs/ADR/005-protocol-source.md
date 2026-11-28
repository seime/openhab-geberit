# ADR-005: Protocol Source and Attribution

## Status

Accepted

## Context

Geberit does not publish its Bluetooth protocol.
The Home Assistant integration [dwd1/geberit_toilet](https://github.com/dwd1/geberit_toilet) v1.4 (MIT license, copyright 2026 dwd1) implements it, with its protocol module obfuscated.
The protocol was decoded from that source and written down in `docs/specs/protocol/spec.md` (from the archived change `add-secure-session`), including the pre-shared key material and data-point numbers.

## Decision

- The Java implementation is a clean re-implementation from the decoded specification; no Python code is copied.
- Protocol constants (UUIDs, command codes, key material, data-point ids) are facts needed for interoperability and are used as-is.
- The binding credits the source in `NOTICE` and in the README.

## Consequences

### Positive

- License-compatible (MIT into EPL-2.0) with clear attribution.

### Negative

- The protocol knowledge is reverse-engineered; device firmware updates may break it without notice.
