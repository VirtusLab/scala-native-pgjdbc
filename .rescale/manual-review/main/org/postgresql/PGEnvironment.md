# org/postgresql/PGEnvironment.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/PGEnvironment.scala
Verdict: S2
Coverage: original 5 enum constants, 3 methods; port 5, 3; missing: none

## Findings
- [S2] Missing `PROPS_BY_NAME` static map and static initializer: Java builds a `private static final Map<String, PGEnvironment>` keyed on `getName()` and throws `IllegalStateException` on duplicate names at class-load time. The Scala port has no equivalent guard. No observable behavior change with the current 5 constants (none have duplicate names), but future additions lose the runtime sanity check. No comment in the port explains the omission. Marked: no

## Accepted adaptations
- Private constructor field names differ (`envName`/`default`/`desc` vs `name`/`defaultValue`/`description`): private, no behavioral difference.
- `@Nullable String` becomes `String | Null` (Scala Native null-safety idiom).
