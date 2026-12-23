# org/postgresql/sspi/ISSPIClient.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/sspi/ISSPIClient.scala
Verdict: S3
Coverage: original 4 methods, port 4; missing: none

## Findings
- [S3] Scaladoc comment in port says "In the Scala Native reimplementation, libpq handles SSPI authentication natively." — this references the abandoned libpq architecture (CLAUDE.md: libpq plan dropped 2026-10). The comment is factually stale but has no effect on the interface contract or any implementation logic. Marked: no (the comment itself provides incorrect justification for a plan that no longer exists, though it does not affect functionality).

## Accepted adaptations
- `@EnableReflectiveInstantiation` added to trait — marked with a comment explaining that `ConnectionFactoryImpl.createSSPI` resolves `SSPIClient` by name via Scala Native reflection, mirroring pgjdbc's `Class.forName` + `getDeclaredConstructor` pattern.
- Java `interface` → Scala `trait`: idiomatic, semantics identical for this use case.
- Checked exceptions rendered via `@throws[SQLException]` / `@throws[IOException]` annotations: idiomatic Scala equivalent, semantically identical.
