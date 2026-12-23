# org/postgresql/util/GT.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/GT.scala
Verdict: S2
Coverage: original 2 methods (`tr`, `translate`), port 2; missing: none

## Findings
- [S2] `private class GT { def translate(...) }` vs `private String translate(...)`: the port's `translate` method has package-level (default) visibility instead of `private`. In Scala 3 a companion object has access to private members of its companion class, so `private` would have been the correct equivalent and would compile. This unnecessarily widens visibility to the whole package. No comment marks the choice. Impact: any code in `org.postgresql.util` that somehow obtains a `GT` instance (not possible today since the class is `private class GT`, so effective impact is zero). Marked: no

## Accepted adaptations
- `bundle` is set to `null` unconditionally (skipping `ResourceBundle.getBundle`) with an inline comment citing scala-native#5338 (javalib `ResourceBundle` lacks `getBundle`) and noting that pgjdbc translations are not ported; behaviour matches pgjdbc on `MissingResourceException` (messages stay untranslated).
- `tr` passes `null` to `translate` when called with no args (`if (args.isEmpty) null else args.toArray`); `translate` replaces it with `GT.noargs` before calling `MessageFormat.format`, producing identical output to the Java path where an empty varargs array is passed through directly.
- `Object` → `AnyRef`, companion-object singleton pattern, `MessageFormat.format(msg, actualArgs: _*)` spreading — all idiomatic Scala/Scala-Native adaptations with equivalent semantics.
