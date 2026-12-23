# org/postgresql/gss/GssAction.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/gss/GssAction.scala
Verdict: S0
Coverage: original 3 methods (hasSpnegoSupport, run, call), port 2 (run, call); missing: hasSpnegoSupport + entire run() body

## Findings
- [S0] `run()`: The entire GSS authentication flow is replaced with `throw new UnsupportedOperationException("libpq handles GSS/SSPI authentication")`. All logic is dropped: GSS credential retrieval from Subject, SPNEGO/Kerberos OID selection, `GSSContext` negotiation, and the wire-protocol token exchange loop (send GSS_TOKEN_REQUEST, receive AuthenticationGSSContinue / ErrorResponse, loop until established). Any Kerberos/GSS connection attempt throws at runtime instead of authenticating. The justification comment claims "libpq handles GSS authentication natively" but CLAUDE.md explicitly states libpq was abandoned in 2026-10; the driver is a 1:1 pgjdbc port that handles its own wire protocol. The justification is factually incorrect and the stub leaves GSS authentication completely broken. Marked: yes (comment present), but stated reason is wrong.
- [S1] `hasSpnegoSupport(GSSManager)` static method is entirely absent. It is called from within `run()` to decide between SPNEGO and Kerberos 5 OIDs. Even if `run()` were reimplemented, this helper would be missing. Marked: no.
- [S2] `PrivilegedAction<Exception>` interface is not implemented. The original class implements both `PrivilegedAction` and `Callable`; the port only implements `Callable`. In pgjdbc, `Subject.doAs(subject, action)` relies on the `PrivilegedAction` interface. No comment explains the omission. Impact: minimal if GSS auth is never invoked through `Subject.doAs`, but it is an unmarked API surface reduction. Marked: no.

## Accepted adaptations
- `LOGGER` is an instance `val` rather than a `static final` field — idiomatic Scala, no behavior difference.
- Constructor parameter `subject: Any | Null` instead of `@Nullable Subject` — acceptable shim for the absent `javax.security.auth.Subject` type in Scala Native.
