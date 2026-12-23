# org/postgresql/util/GettableHashMap.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/GettableHashMap.scala
Verdict: S2
Coverage: original 0 methods (empty body, inherits all from HashMap), port 1 (added explicit `get` override); missing: none

## Findings
- [S2] `get(key: K): V | Null` (Scala, line 21-22) vs absent in Java: The port adds an explicit `get` override delegating to `super[HashMap].get(key.asInstanceOf[Object])`, annotated `@targetName("gettableGet")`. The Java original has an empty body — Java's type erasure makes `HashMap.get(Object)` satisfy `Gettable.get(K)` implicitly. In Scala, the compiler requires an explicit bridge. The behavior is identical, but no comment in the class explains why this method was added where the original has none. Impact: none observable; the override is a faithful bridge. Marked: no

## Accepted adaptations
- None.
