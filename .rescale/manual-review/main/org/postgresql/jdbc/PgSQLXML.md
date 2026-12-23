# jdbc/PgSQLXML.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/jdbc/PgSQLXML.scala
Verdict: S0
Coverage: original 10 methods, port 0 (all missing); missing: free, getBinaryStream, getCharacterStream, getSource, getString, setBinaryStream, setCharacterStream, setResult, setString, checkFreed, ensureInitialized, initialize

## Findings
- [S0] Port class is `abstract` skeleton with no method implementations vs concrete `public class PgSQLXML` in original: ALL 10 public/private methods are absent (free, getBinaryStream, getCharacterStream, getSource, getString, setBinaryStream, setCharacterStream, setResult, setString, plus private helpers checkFreed, ensureInitialized, initialize). The class cannot be instantiated and no SQLXML functionality exists. Impact: SQLXML support is completely non-functional; any code path that creates or uses a PgSQLXML instance will fail at runtime. Marked: no (the comment says "Phase F ports the real XML streaming logic" but no divergence comment marks individual missing methods, and the skeleton is treated as a deliverable without noting Phase F is pending).
- [S0] Fields `active`, `freed`, `lock` (ResourceLock), `byteArrayOutputStream`, `stringWriter`, `domResult` are all absent from the port. These back the write-side state machine (setBinaryStream/setCharacterStream/setResult → ensureInitialized flush path). Their absence means even if methods were added they could not function correctly. Impact: data corruption / NullPointerException on any write-then-read path. Marked: no.
- [S1] Fields `data` and `initialized` are promoted to `var` on the primary constructor and exposed as `val conn` — in the original these are private instance fields. Impact: encapsulation broken; external code could mutate object state directly (bypasses lock and state-machine guards). Marked: no.

## Accepted adaptations
- None. The file is a Phase A stub; no JVM-to-Native adaptation has been attempted yet.
