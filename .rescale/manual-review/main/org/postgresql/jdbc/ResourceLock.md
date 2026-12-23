# jdbc/ResourceLock.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/ResourceLock.scala
Verdict: OK
Coverage: original 2 methods, port 2; missing: none

## Findings
None.

## Accepted adaptations
- `extends ReentrantLock implements AutoCloseable` → `extends ReentrantLock with AutoCloseable`: standard Scala mixin syntax, semantically identical.
