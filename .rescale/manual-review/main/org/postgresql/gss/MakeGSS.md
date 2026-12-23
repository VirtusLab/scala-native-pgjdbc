# org/postgresql/gss/MakeGSS.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/gss/MakeGSS.scala
Verdict: S0
Coverage: original 2 methods (`authenticate`, `getCurrentSubject`) + static initializer, port 1; missing: `getCurrentSubject`, all GSS credential/Subject/LoginContext/GssAction logic

## Findings

- [S0] `authenticate()` port always throws `PSQLException(NOT_IMPLEMENTED)` vs original full implementation: The entire body of `authenticate()` is replaced by an unconditional `throw new PSQLException("GSS authentication is handled natively by libpq ...", PSQLState.NOT_IMPLEMENTED)`. All of the following is dropped: jaasApplicationName/kerberosServerName defaults, `getCurrentSubject()`, credential check on the Subject's private credentials, `LoginContext.login()` for JAAS, `GssEncAction`/`GssAction` dispatch, `Subject.doAs`/`Subject.callAs` invocation, and the result-rethrow logic. Any user attempting Kerberos/GSS authentication will always receive a PSQLException regardless of their configuration. The comment justifying this ("libpq handles GSS authentication natively") is factually incorrect: CLAUDE.md explicitly states the libpq approach was abandoned in 2026-10, and "code that still calls or assumes libpq must be re-ported from pgjdbc." The stated reason is therefore void, leaving the divergence unjustified and GSS auth entirely broken. Impact: Kerberos/GSS authentication is completely non-functional. Marked: yes (comment present, but justification is demonstrably wrong per CLAUDE.md).

- [S1] `getCurrentSubject()` private method absent: The original has a private `getCurrentSubject()` that handles both pre-Java-18 (`AccessController.getContext()` + `Subject.getSubject()`) and Java-18+ (`Subject.current()`) paths via reflection. The port omits it entirely. Beyond the main S0 finding, any future re-port of `authenticate()` would need this logic reconstructed from scratch. Impact: Supporting method needed for correct Subject resolution is gone. Marked: no.

- [S1] Error message and SQLState differ: Original throws `PSQLException(GT.tr("GSS Authentication failed"), PSQLState.CONNECTION_FAILURE, cause)` only on failure. Port throws `PSQLException("GSS authentication is handled natively by libpq in the Scala Native driver", PSQLState.NOT_IMPLEMENTED)` always (not on failure, unconditionally, no cause). Error message is not localised via `GT.tr`, SQLState is `NOT_IMPLEMENTED` instead of `CONNECTION_FAILURE`. Marked: no (comment does not address these specifics).

## Accepted adaptations

- `object MakeGSS` with a `private[gss] class MakeGSS` companion solely for `classOf[MakeGSS]` logger naming: idiomatic Scala/Scala Native adaptation of a Java static class, no logic change.
- Removal of static initializer block and reflection-based `MethodHandle` fields: justified only under the libpq stub rationale; since that rationale is void (see S0 above), this is part of the S0 finding rather than an accepted adaptation.
