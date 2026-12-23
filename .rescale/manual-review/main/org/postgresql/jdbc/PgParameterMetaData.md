# org/postgresql/jdbc/PgParameterMetaData.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgParameterMetaData.scala
Verdict: OK
Coverage: original 12 methods, port 12; missing: none

## Findings
None.

## Accepted adaptations
- `@Positive` Checker Framework annotation dropped on `getParameterClassName` — no runtime effect, not applicable in Scala.
- `checkParamIndex`: Java relies on autoboxing of `int` to `Object` for `GT.tr(String, Object...)` varargs; Scala port wraps explicitly with `Integer.valueOf(param)` and `Integer.valueOf(oids.length)` — semantically identical, required for correct Scala vararg dispatch.
- `Class<?>` / `<T>` generics spelled as `Class[?]` / `[T]` — idiomatic Scala, no behavioral change.
