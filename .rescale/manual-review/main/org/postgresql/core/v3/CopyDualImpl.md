# org/postgresql/core/v3/CopyDualImpl.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/CopyDualImpl.scala
Verdict: OK
Coverage: original 7 methods, port 7; missing: none

## Findings
None.

## Accepted adaptations
- `handleCopydata` visibility changed from Java `protected` to Scala `protected[v3]`: Java's `protected` grants both subclass and package-level access; Scala's plain `protected` is subclass-only, so `protected[v3]` is the correct equivalent. Marked with inline comment.
- Nullable return types (`byte @Nullable []`) expressed as `Array[Byte] | Null` — standard Scala 3 / Scala Native Null-safety idiom.
