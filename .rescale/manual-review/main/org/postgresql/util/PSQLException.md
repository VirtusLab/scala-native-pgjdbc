# util/PSQLException.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/util/PSQLException.scala
Verdict: S2
Coverage: original 4 constructors + 1 accessor, port 4 constructors + 1 accessor; missing: none

## Findings

- [S2] Primary Scala constructor `PSQLException(msg: String | Null, sqlState: String | Null, cause: Throwable | Null)` is public with no Java equivalent: Java exposes no `(String, String, Throwable)` constructor — callers must go through `PSQLState`. The Scala primary is always public by language rules, letting callers bypass PSQLState and pass arbitrary raw SQL state strings directly. No comment explaining the divergence. Impact: minor API widening; could mask misuse by callers that skip PSQLState. Marked: no.

- [S2] `def this(msg: String | Null, state: PSQLState | Null, cause: Throwable)` — `cause` is typed `Throwable` (non-nullable) whereas Java's first constructor is `PSQLException(@Nullable String, @Nullable PSQLState, @Nullable Throwable)`. With explicit nulls enabled in this project, `null` cannot be passed as `cause` via this secondary constructor overload. Impact: type-level narrowing of a public API parameter; callers that pass a null cause explicitly (unusual but valid Java) cannot use this overload. Marked: no.

## Accepted adaptations

- `PSQLException(ServerErrorMessage, detail)` routes via 3-arg primary (`this(msg, sqlState, null)`) instead of Java's 2-arg `super(msg, sqlState)`: functionally equivalent since passing null cause is identical to the no-cause 2-arg SQLException constructor.
