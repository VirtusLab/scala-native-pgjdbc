# jdbc/PgClob.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgClob.scala
Verdict: OK
Coverage: original 9 methods, port 9; missing: none

## Findings
None.

## Accepted adaptations
- `try (ResourceLock ignore = lock.obtain()) { … }` → explicit `val ignore = lock.obtain(); try { … } finally { ignore.close() }` — Scala has no try-with-resources; semantically identical.
- `assertPosition(i, j)` (Java implicit int→long widening) → `assertPosition(i, j.toLong)` — explicit widening required in Scala; same behavior.
- `lo.seek((int) i - 1)` → `lo.seek(i.toInt - 1)` — equivalent cast expression in Scala.
