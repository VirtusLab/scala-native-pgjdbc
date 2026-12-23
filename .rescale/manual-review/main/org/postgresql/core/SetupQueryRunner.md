# org/postgresql/core/SetupQueryRunner.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/SetupQueryRunner.scala
Verdict: OK
Coverage: original 2 methods (run, SimpleResultHandler inner class with 3 members), port 2; missing: none

## Findings
None.

## Accepted adaptations
- Java `class SetupQueryRunner` with `static` members → Scala `object SetupQueryRunner`: idiomatic, no behavioral difference.
- Java `private static class SimpleResultHandler` → Scala `private class SimpleResultHandler` inside the object: equivalent scope and lifecycle.
- `@Nullable List<Tuple>` → `JList[Tuple] | Null`: standard Scala Native nullability encoding.
