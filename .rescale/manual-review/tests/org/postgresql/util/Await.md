# test/java/org/postgresql/util/Await.java
Port: scala-native-jdbc-postgres-tests/src/test/scala/org/postgresql/util/Await.scala
Verdict: OK
Coverage: original 1 method (`until`) + 1 nested type (`Condition`), port 1 method + 1 nested type; missing: none

## Findings
None.

## Accepted adaptations
- `class Await` with one static method → `object Await`: standard Scala idiom for static-only utility classes.
- `interface Condition { boolean get(); }` → `trait Condition { def get(): Boolean }`: standard Java-to-Scala type mapping.
- `@throws[InterruptedException]` annotation retained on the ported method.
