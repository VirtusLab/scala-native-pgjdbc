# org/postgresql/jdbc/PgBlob.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgBlob.scala
Verdict: OK
Coverage: original 3 methods, port 3; missing: none

## Findings
None.

## Accepted adaptations
- `try (ResourceLock ignore = lock.obtain())` (try-with-resources) replaced by explicit `try/finally { ignore.close() }` — standard Java→Scala idiom; functionally equivalent assuming `ResourceLock.close()` does not throw, which is the normal contract for a lock handle.
- Cast precedence: Java `(int) pos - 1` → Scala `(pos.toInt) - 1`; Java `(int) (pos - 1)` → Scala `(pos - 1).toInt` — both produce the same numeric result.
