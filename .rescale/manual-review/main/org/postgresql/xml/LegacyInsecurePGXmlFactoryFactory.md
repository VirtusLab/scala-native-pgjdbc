# org/postgresql/xml/LegacyInsecurePGXmlFactoryFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xml/LegacyInsecurePGXmlFactoryFactory.scala
Verdict: S3
Coverage: original 6 methods, port 6 stubs; missing: none

## Findings
- [S3] All 6 methods (`newDocumentBuilder`, `newTransformerFactory`, `newSAXTransformerFactory`, `newXMLInputFactory`, `newXMLOutputFactory`, `createXMLReader`) throw `UnsupportedOperationException` instead of delegating to the JVM XML factories. This is marked by a class-level Scaladoc comment explaining that XML factories are not supported on Scala Native. Impact: any caller of these methods will receive `UnsupportedOperationException` at runtime instead of a usable factory; this is intentional and inherent to the platform. Marked: yes

## Accepted adaptations
- All 6 methods stubbed to `throw new UnsupportedOperationException(...)` — marked via class Scaladoc; valid because Scala Native provides no implementations of `javax.xml.parsers.*`, `javax.xml.stream.*`, `javax.xml.transform.*`, or `org.xml.sax.*`.
- Singleton `INSTANCE` moved from `public static final` field on the class to a companion object `val` — idiomatic Scala, no behavioral change.
