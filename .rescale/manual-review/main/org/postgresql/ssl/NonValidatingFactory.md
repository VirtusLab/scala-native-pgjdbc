# ssl/NonValidatingFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/ssl/NonValidatingFactory.scala
Verdict: S2
Coverage: original 1 constructor + 3 methods (NonValidatingTM), port 1 constructor + 3 methods; missing: none

## Findings
- [S2] `object NonValidatingFactory { class NonValidatingTM ... }` vs `public static class NonValidatingTM` (Java inner): The static nested class has been moved to the Scala companion object without a comment explaining the structural change. The behavioral impact is zero — the class is still accessible as `NonValidatingFactory.NonValidatingTM` and no logic differs — but the move is unmarked. Marked: no

## Accepted adaptations
- Primary constructor body placed in a `locally { ... }` block — standard Scala idiom for parameterized primary constructor initialization code.
- `new TrustManager[]{new NonValidatingTM()}` → `Array[TrustManager](new NonValidatingFactory.NonValidatingTM())` — idiomatic Scala array literal, equivalent.
- `new X509Certificate[0]` → `new Array[X509Certificate](0)` — equivalent zero-length array construction.
