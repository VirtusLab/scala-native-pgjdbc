# org/postgresql/jdbc/PSQLSavepoint.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PSQLSavepoint.scala
Verdict: S2
Coverage: original 4 methods, port 4; missing: none

## Findings
- [S2] `isValidFlag` (Scala) vs `isValid` (Java): private field renamed without a comment explaining why. The rename is purely internal (private field, no behavioral change), but the divergence is unmarked.  Impact: none observable. Marked: no

## Accepted adaptations
- Unified private primary constructor collects all fields; two `def this(...)` auxiliaries reproduce the two Java constructors faithfully.
- `name.nn` calls in `getSavepointName` and `getPGName` to satisfy Scala Native explicit-nullability; matches the original `@Nullable String name` semantics.
- `getPGName`: early-return pattern replaced by if/else expression — semantically identical, idiomatic Scala.
