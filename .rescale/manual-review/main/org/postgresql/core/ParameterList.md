# org/postgresql/core/ParameterList.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/ParameterList.scala
Verdict: OK
Coverage: original 21 methods, port 21; missing: none

## Findings
None.

## Accepted adaptations
- Java `interface` → Scala `trait`: idiomatic Scala 3 equivalent.
- Checker-framework annotations (`@Positive`, `@NonNegative`) dropped — static analysis only, no runtime effect.
- `@Nullable Object @Nullable [] getValues()` encoded as `Array[AnyRef | Null] | Null` — correct Scala 3 / Scala Native nullable encoding that preserves both nullabilities (array itself and each element).
