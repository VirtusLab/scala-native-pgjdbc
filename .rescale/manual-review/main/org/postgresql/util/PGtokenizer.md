# util/PGtokenizer.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGtokenizer.scala
Verdict: S2
Coverage: original 15 methods, port 15; missing: none

## Findings
- [S2] `protected[util] var tokens` vs `protected List<String> tokens`: Java `protected` grants access to both the same package and subclasses from any package. Scala `protected[util]` grants access to the entire `org.postgresql.util` package but NOT to subclasses residing outside that package (e.g. geometric subclasses in `org.postgresql.geometric`). If any subclass outside `util` accesses `tokens` directly, it will fail to compile. No comment marks this narrowing. Impact: potential compilation failure for external subclasses; no runtime impact as long as only in-package code accesses the field. Marked: no

## Accepted adaptations
- Static initializer block replaced by `val CLOSING_TO_OPENING_CHARACTER` in companion object — idiomatic Scala equivalent.
- `for` loop with comma-separated init replaced by `while` loop with explicit `p += 1` — exact same semantics, standard Scala Native pattern.
- Java `static` methods moved to companion object `PGtokenizer` — standard Scala equivalent; call sites using `PGtokenizer.remove(...)` etc. are identical.
- `Character | Null` annotation on `ch` for the map lookup result — required for Scala Native null safety, no behavior change.
