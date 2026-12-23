# hostchooser/GlobalHostStatusTracker.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/hostchooser/GlobalHostStatusTracker.scala
Verdict: S3
Coverage: original 2 methods + 1 inner class (HostSpecStatus with constructor + toString), port 2 methods + 1 inner class; missing: none

## Findings
None.

## Accepted adaptations
- `hostStatusMap` widened from `private` to `private[hostchooser]`: marked with a comment explaining that pgjdbc tests access it via `getDeclaredField`, which is unavailable on Scala Native; widening to package scope is the minimal-footprint fix.
- `try (ResourceLock ignore = lock.obtain())` → manual `try/finally { ignore.close() }`: Scala / Scala Native does not have try-with-resources for `AutoCloseable`; the semantics are identical.
- `1000000` literal → `1000000L`: no behavioral difference (both operands of a Long division).
- Java package-private `getCandidateHosts` → `private[hostchooser]`: idiomatic Scala equivalent of Java package-private.
- Static inner class `HostSpecStatus` → inner class of the companion `object`: idiomatic Scala equivalent of a static nested class.
