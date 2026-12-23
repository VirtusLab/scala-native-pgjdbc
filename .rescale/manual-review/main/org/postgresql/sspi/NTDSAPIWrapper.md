# org/postgresql/sspi/NTDSAPIWrapper.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/sspi/NTDSAPIWrapper.scala
Verdict: S2
Coverage: original 1 method (DsMakeSpn), port 1; missing: none (method present but fully stubbed)

## Findings
- [S2] `DsMakeSpn` body replaced with unconditional `throw new UnsupportedOperationException("libpq handles GSS/SSPI authentication")`: the class-level Scaladoc marks this as a deliberate stub, so the divergence is marked. However, the stated justification ("libpq handles SSPI/SPN natively") contradicts the architecture decision recorded in CLAUDE.md—libpq was abandoned in 2026-10, and code that still assumes libpq must be re-ported from pgjdbc. The justification is therefore outdated/wrong. Impact: any future SSPI-authenticated connection attempt on Windows will always fail with UnsupportedOperationException rather than constructing a real SPN; the original method would have worked. Additionally, the declared throws type changes from `LastErrorException` (JNA) to nothing declared (implicit RuntimeException via UOE), which callers catching `LastErrorException` specifically would miss—though this is secondary to the stub itself. Marked: yes, but justification is incorrect per current project architecture.

## Accepted adaptations
- None. The class-level comment marks the stub but the reason given (libpq) is inconsistent with the documented architecture.
