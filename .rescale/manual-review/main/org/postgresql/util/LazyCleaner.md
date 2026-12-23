# util/LazyCleaner.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/LazyCleaner.scala
Verdict: OK
Coverage: original 3 members (Cleanable.clean, CleaningAction.onClean, LazyCleaner.register), port 3; missing: none

## Findings
None.

## Accepted adaptations
- Java nested interfaces (`Cleanable<T>`, `CleaningAction<T>`) moved to companion object as traits — standard Scala idiom for nested types; semantically identical.
- `@throws[T]` annotations added to `clean()` and `onClean()` to preserve the checked-exception contract across the JVM boundary.
