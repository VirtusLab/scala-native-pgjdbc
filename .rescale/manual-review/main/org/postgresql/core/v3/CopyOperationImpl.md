# org/postgresql/core/v3/CopyOperationImpl.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/v3/CopyOperationImpl.scala
Verdict: S2
Coverage: original 10 methods, port 10; missing: none

## Findings

- [S2] `handleCommandStatus` (Scala line 58, no modifier) vs Java `void handleCommandStatus(String status)` (package-private): The Java method has no access modifier, making it package-private. In Scala, no modifier means public. The class-level comment on line 21 explicitly documents the project convention — "Java package-private members (no modifier) are ported as `private[v3]`" — but `handleCommandStatus` is inconsistently left public. All other package-private members (`init`, `queryExecutor`, `rowFormat`, `fieldFormats`, `handledRowCount`) correctly use `private[v3]`. Impact: The method becomes callable from outside package `v3`, widening the API surface unintentionally. No logic change. Marked: no.

## Accepted adaptations

- `getQueryExecutor()` ported as `protected[v3]` instead of `protected`: marked at line 38; justified because Scala `protected` does not grant package access, `protected[v3]` preserves both the subclass and same-package access that Java `protected` provides.
- `handleCopydata` ported as `protected[v3]` abstract: same justification, marked at line 71.
- Nullable fields (`queryExecutor`, `fieldFormats`) represented as union types (`T | Null`) with `castNonNull` calls: standard Scala Native adaptation pattern.
- `Long.parseLong` qualified as `java.lang.Long.parseLong`: necessary because Scala's `Long` is a value type without that static method.
