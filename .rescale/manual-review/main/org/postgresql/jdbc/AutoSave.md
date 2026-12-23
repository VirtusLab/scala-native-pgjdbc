# org/postgresql/jdbc/AutoSave.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/AutoSave.scala
Verdict: S3
Coverage: original 2 methods (`value()`, `of(String)`), port 2; missing: none

## Findings
- [S3] `AutoSave.of` in Scala companion object uses `values.find(_.name() == name).getOrElse(throw ...)` instead of Java's `Enum.valueOf(...)`: Scala 3 enum's built-in `valueOf` produces a differently worded exception message; the port replicates the exact Java message `"No enum constant org.postgresql.jdbc.AutoSave.<NAME>"` manually. Impact: none — behavior is identical for valid inputs and error message is preserved for invalid ones. Marked: yes (comment in source).

## Accepted adaptations
- `of` re-implements `Enum.valueOf` via `values.find` to preserve the Java exception message format, which Scala 3's enum `valueOf` does not match; marked with an inline comment.
