# util/PGbytea.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PGbytea.scala
Verdict: S2
Coverage: original 8 methods, port 8; missing: none

## Findings
- [S2] `toPGLiteral` throw branch: format string changed from `"Can't convert {0} to {1} literal"` (Java) to `"Can''t convert {0} to {1} literal"` (Scala, line 242). Java's MessageFormat interprets `'t` as the start of a quoted literal section, potentially mangling the format output; `''` is the correct MessageFormat escape for a literal apostrophe. The Scala version is arguably more correct, but the change is unmarked — no comment explains why the format string was altered. Impact: the text of the `IllegalArgumentException` message thrown for unsupported input types will differ from the Java original. Marked: no.

## Accepted adaptations
- `class PGbytea` (static-only) → `object PGbytea`: standard Scala companion-object idiom for Java static utility classes.
- `for` loops → `while` loops with explicit index variable: idiomatic Scala Native style, fully equivalent.
- `@PolyNull` annotations → `Array[Byte] | Null` / `String | Null` union types: equivalent Scala 3 explicit-null representation.
- `++i` pre-increment inside expression → sequential `i += 1` + read: equivalent and clearer.
- `instanceof` chain → `match` with typed cases: equivalent in all reachable branches.
- `.asInstanceOf[AnyRef]` casts on `GT.tr` vararg arguments: required by Scala's stricter vararg typing, no behavior change.
- `@deprecated` annotation retains deprecation signal without the `@Deprecated` Java annotation.
