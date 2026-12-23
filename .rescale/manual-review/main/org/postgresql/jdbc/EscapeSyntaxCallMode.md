# org/postgresql/jdbc/EscapeSyntaxCallMode.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/EscapeSyntaxCallMode.scala
Verdict: S3
Coverage: original 2 methods (`of`, `value`) + 3 enum constants, port 2 methods + 3 enum constants; missing: none

## Findings
- [S3] `of` in companion object uses `boundary`/`break` with an explicit `while` index loop instead of Java's `for`-each with `return`: marked with an inline comment citing the Scala Native unwinder cost of throwing `boundary.Break` through a closure. Logic is fully preserved. Marked: yes

## Accepted adaptations
- `boundary { while … break(x) }` replaces Java `for`/`return` in `of`: commented in source, no behavioral difference.
- `private val _value` (companion-accessible in Scala) replaces `private final String value` (enum-class-private in Java): equivalent encapsulation under Scala companion access rules.
