# jdbc/PSQLWarningWrapper.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PSQLWarningWrapper.scala
Verdict: OK
Coverage: original 3 methods (constructor, addWarning, getFirstWarning), port 3; missing: none

## Findings
None.

## Accepted adaptations
- `private[jdbc]` replaces Java package-private (no modifier): equivalent scope within the `jdbc` package.
- Primary constructor parameter used directly to initialise both `firstWarning` (val) and `lastWarning` (var), matching the Java constructor body exactly.
