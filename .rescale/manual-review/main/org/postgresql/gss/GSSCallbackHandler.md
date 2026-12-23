# org/postgresql/gss/GSSCallbackHandler.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/gss/GSSCallbackHandler.scala
Verdict: S2
Coverage: original 2 (constructor + `handle`), port 1 (constructor only); missing: `handle`

## Findings
- [S2] `handle(Callback[])` is entirely absent and the class does not implement `CallbackHandler`. Marked with a comment claiming "libpq handles GSS authentication natively; this callback handler is not used." However, per CLAUDE.md the libpq plan was abandoned in 2026-10 and "code that still calls or assumes libpq must be re-ported from pgjdbc." The stated justification is therefore factually incorrect. The entire dispatch logic (TextOutputCallback INFO/ERROR/WARNING printing, NameCallback user assignment, PasswordCallback password assignment with null guard, UnsupportedCallbackException for unrecognised callbacks) is dropped with no valid excuse. Impact: if GSSCallbackHandler is ever instantiated and passed where a CallbackHandler is required, the port will fail to compile; at runtime, GSS authentication via GSSAPI callbacks is completely non-functional. Marked: yes (comment present, but justification is wrong).

## Accepted adaptations
- None. The only adaptation comment references the abandoned libpq plan and is not a valid justification.
