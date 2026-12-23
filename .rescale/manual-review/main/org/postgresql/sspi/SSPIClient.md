# org/postgresql/sspi/SSPIClient.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/sspi/SSPIClient.scala
Verdict: S2
Coverage: original 5 methods (isSSPISupported, makeSPN, startSSPI, continueSSPI, sendSSPIResponse, dispose), port 4 (isSSPISupported, startSSPI, continueSSPI, dispose); missing: makeSPN, sendSSPIResponse (private helpers, not part of public API; irrelevant since the port is a stub)

## Findings

- [S2] All methods reference "libpq handles SSPI authentication natively" as the justification for making this class a full no-op stub, but CLAUDE.md explicitly states the libpq plan was abandoned in 2026-10 and that code still assuming libpq must be re-ported from pgjdbc. The divergence is marked (the class-level Scaladoc and each method's comment explain why it is a stub), but the stated justification is factually incorrect. The pragmatically correct reason — Scala Native does not target Windows so SSPI cannot be exercised — is never stated. Impact: misleads future maintainers into thinking SSPI is handled elsewhere when it is not handled at all; risks incorrect assumptions if SSPI support is ever revisited. Marked: yes (but justification is wrong).

- [S2] `startSSPI()` and `continueSSPI()` throw `PSQLException(…, PSQLState.NOT_IMPLEMENTED)` instead of performing the SSPI handshake. The original performs a real Waffle/JNA negotiation cycle with wire-protocol writes (`sendSSPIResponse`). Since `isSSPISupported()` always returns `false` in the port, neither method is reachable in normal control flow, so there is no observable behavior change on any path that matters. The exception messages again reference libpq. Marked: yes (same wrong justification).

- [S2] `dispose()` is a no-op. The original nulls out and disposes `sspiContext` and `clientCredentials`. Because the port never creates those objects (the whole class is a stub), there is genuinely nothing to clean up — the no-op is equivalent. Marked: yes (comment says "Nothing to clean up in the Scala Native stub").

## Accepted adaptations

- Full stub is pragmatically defensible: SSPI is Windows-only and Scala Native does not target Windows; there is no cross-platform equivalent of Waffle/JNA. The stub correctly returns `false` from `isSSPISupported()` so the driver never attempts SSPI negotiation.
- Companion object holds `SSPI_DEFAULT_SPN_SERVICE_CLASS` instead of a Java `public static final` field — idiomatic Scala, no behavioral change.
- Static initializer for `SEC_BUFFER_DESC_FACTORY` (reflection-based SecBufferDesc factory) is absent — no reflection in Scala Native, and the whole authentication path is stubbed out anyway.
