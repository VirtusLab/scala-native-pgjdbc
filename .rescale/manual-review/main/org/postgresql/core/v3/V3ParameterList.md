# org/postgresql/core/v3/V3ParameterList.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/V3ParameterList.scala
Verdict: S2
Coverage: original 6 methods, port 6; missing: none

## Findings
- [S2] `trait V3ParameterList` vs `interface V3ParameterList`: The Java interface is package-private (no access modifier on a top-level type defaults to package-private in Java), but the Scala `trait` has no access modifier, making it `public` in Scala. External code that could not previously reference or implement `V3ParameterList` now can. Impact: API surface widening; no behavior change within the driver. Marked: no

## Accepted adaptations
- `interface` → `trait`: standard Scala mapping for a Java interface.
- `@Nullable` annotations replaced by union types (`Array[Byte] | Null`, `Array[Array[Byte] | Null] | Null`, etc.): correct nullable modeling in Scala 3 / Scala Native without checker-framework.
- `@throws[SQLException]` on `checkAllParametersSet()`: equivalent to Java `throws SQLException`.
