# org/postgresql/plugin/AuthenticationPlugin.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/plugin/AuthenticationPlugin.scala
Verdict: S3
Coverage: original 1 methods, port 1; missing: none

## Findings
None.

## Accepted adaptations
- `@EnableReflectiveInstantiation` added to the trait (marked with an inline comment) so that `ObjectFactory` can instantiate plugin implementations by class name via Scala Native reflection, substituting for Java's `Class.forName` / `newInstance` reflective instantiation path.
- `interface` → `trait` and `char @Nullable []` → `Array[Char] | Null`: idiomatic Scala 3 / Scala Native equivalents; semantics preserved.
