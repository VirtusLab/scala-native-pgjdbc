# org/postgresql/util/NumberParser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/NumberParser.scala
Verdict: S2
Coverage: original 1 method, port 1; missing: none

## Findings
- [S2] `var done = false` / `done = true` replacing Java `break` in the outer while loop (port line 46-62): The logic is semantically equivalent — after the inner digit-verification while completes, `done = true` causes the outer while to exit on its next guard check, matching the Java `break`. However, there is no comment in the port source explaining the divergence. The background guidance mentions `boundary/break` as the canonical Scala Native adaptation for `break`; a `done` flag achieves the same result but the choice is unexplained. Impact: none observable. Marked: no.

## Accepted adaptations
- Java `class NumberParser` with `static` members → Scala `object NumberParser` (idiomatic Scala equivalent).
- `b - '0'` (Java int arithmetic, implicitly widened to long) → `(b - '0').toLong` (explicit cast, same result).
- Explicit parentheses added around sub-expressions in the `if ((neg && len == 2) || (!neg && len == 1))` condition for clarity; Java operator-precedence is identical.
- `@SuppressWarnings("StaticAssignmentOfThrowable")` omitted (Java IDE annotation, no behavioral effect).
