# org/postgresql/gss/GssEncAction.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/gss/GssEncAction.scala
Verdict: S0
Coverage: original 4 methods (constructor, hasSpnegoSupport, run, call), port 3 (constructor, run, call); missing: hasSpnegoSupport, all GSS logic in run()

## Findings
- [S0] `run()` in port throws `UnsupportedOperationException("libpq handles GSS/SSPI authentication")` vs Java `run()` which performs a full GSS handshake (credential acquisition, GSSContext setup, token exchange loop, `pgStream.setSecContext`). The entire wire-protocol GSS encryption path is dropped. Impact: any connection that requests GSS encryption will fail with `UnsupportedOperationException` at runtime instead of negotiating. Marked: yes — but the stated justification ("libpq handles GSS encryption natively") directly contradicts the documented architecture decision: CLAUDE.md states the libpq plan was abandoned in 2026-10 and the driver is a 1:1 pgjdbc wire-protocol port; the justification is therefore factually wrong, not merely weak.
- [S2] The comment justification ("libpq handles GSS encryption natively") is internally inconsistent with the project's own CLAUDE.md, which states libpq was abandoned as the implementation strategy. This means the stub has no valid architectural excuse and the missing logic must be ported from pgjdbc. Marked: yes (wrong justification).

## Accepted adaptations
- `PrivilegedAction<Exception>` interface not implemented — no JVM security manager on Scala Native; acceptable.
- `LOGGER` changed from `private static final` to instance `val` — functionally equivalent for logging purposes.
- `subject` typed as `Any | Null` instead of `javax.security.auth.Subject` — `javax.security.auth` not available on Scala Native; acceptable shim.
