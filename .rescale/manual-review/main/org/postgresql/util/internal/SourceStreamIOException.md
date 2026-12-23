# util/internal/SourceStreamIOException.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/internal/SourceStreamIOException.scala
Verdict: OK
Coverage: original 3 members (constructor + getBytesRemaining + getCause), port 3; missing: none

## Findings
None.

## Accepted adaptations
- `synchronized` method modifier replaced by `synchronized { ... }` block body — identical JVM monitor semantics in Scala.
- Java cast `(IOException) castNonNull(super.getCause())` becomes `castNonNull(super.getCause()).asInstanceOf[IOException]` — equivalent.
