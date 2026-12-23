# replication/fluent/logical/LogicalStreamBuilder.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/replication/fluent/logical/LogicalStreamBuilder.scala
Verdict: OK
Coverage: original 9 methods, port 9; missing: none

## Findings
None.

## Accepted adaptations
- `withSlotOptions`: Java enhanced for-loop over `stringPropertyNames()` replaced by an explicit iterator while-loop — identical semantics, standard Scala Native pattern.
- `castNonNull(options.getProperty(propertyName))` replaced by `.nn` — equivalent null-assertion for Scala Native's explicit-nulls mode.
- `@Nullable String` return type of `getSlotName()` expressed as `String | Null` — idiomatic Scala 3 explicit-nulls equivalent.
