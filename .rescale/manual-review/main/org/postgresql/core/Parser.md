# org/postgresql/core/Parser.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/core/Parser.scala
Verdict: S2
Coverage: original 43 methods (41 in Parser + SqlParseState.startMatches/getMatchedPosition), port 43; missing: none

## Findings
- [S2] `modifyJdbcCall`: `val sb = new StringBuilder(...)` (Scala line 1413) vs `StringBuilder sb = new StringBuilder(...)` (Java line 1217): the port's unqualified `StringBuilder` resolves to `scala.collection.mutable.StringBuilder`, not `java.lang.StringBuilder` as everywhere else in the file. `append`/`insert`/`charAt`/`length` behave the same, so the output SQL does not change, but this is an unmarked type substitution that adds a wrapper object. Impact: none observable (a small allocation and indirection). Marked: no

## Accepted adaptations
- `escapeFunctionArguments`: the reflective `Method.invoke` is replaced by a direct `FunctionHandler` call. The port rethrows `SQLException` and wraps every other `Throwable` in `PSQLException(msg | "no message", SYSTEM_ERROR)`, which is what the `InvocationTargetException` unwrapping does in Java. Marked.
- `escapeFunctionArguments`: the argument loop uses a `moreArgs` flag instead of `while(true)`/`break`, to avoid nested-boundary throws on Native. Equivalent. Marked.
- `parseWithCommandType`: returns `null` early through if/else, and the whitespace/comment skip loop uses a `skipping` flag. Equivalent, including the index advance after `parseLineComment`/`parseBlockComment`. Marked.
- `modifyJdbcCall`: the `needComma` scan uses a `scanning` flag instead of `break`. Equivalent. Marked.
- `SqlParseState.startMatches`/`getMatchedPosition`: index loops instead of for-each with `break`, for Native performance. Equivalent. Marked.
- `parseSql`: `break state_switch` / `continue` are replaced by a per-iteration local `boundary` (stateSwitch) and an index loop. Control flow is the same: '(' and ')' still fall through to `newsql.append(c)`, and an unmatched `{` still appends.
- Keyword parsers keep pgjdbc's off-by-one length guards exactly (`parseInsertKeyword` offset+7, `parseBeginKeyword` offset+6, `parseAtomicKeyword` offset+7).
- The `String...` varargs are converted to `Array[String] | Null`; Java's null and empty-array semantics are kept. A null array still raises an NPE in `addReturning` (through `.nn`).
- Java `for`/`++i` loops (parseSingleQuotes, parseDoubleQuotes, parseDollarQuotes, parseLineComment, parseBlockComment, the main parse loop) are rewritten as `while` with explicit increments. Index semantics are checked equal.
- All exception messages and SQLStates are the same (STATEMENT_NOT_ALLOWED_IN_FUNCTION_CALL, SYNTAX_ERROR, SYSTEM_ERROR, NumberFormatException text, IllegalStateException text).
