# org/postgresql/core/v3/CopyInImpl.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/CopyInImpl.scala
Verdict: OK
Coverage: original 5 methods, port 5 methods; missing: none

## Findings
None.

## Accepted adaptations
- `protected` -> `protected[v3]`: Java's `protected` grants both subclass and same-package access; Scala's `protected` is subclass-only, so `protected[v3]` is the correct Scala equivalent. Marked with an inline comment.
