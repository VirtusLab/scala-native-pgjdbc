# org/postgresql/xml/DefaultPGXmlFactoryFactory.java
Port: scala-native-jdbc-postgres/src/main/scala/org/postgresql/xml/DefaultPGXmlFactoryFactory.scala
Verdict: S3
Coverage: original 6 public methods + 4 private helpers, port 6 public stubs; missing (intentionally, as stubs): getDocumentBuilderFactory, setFeatureQuietly, setAttributeQuietly, setFactoryProperties, setPropertyQuietly

## Findings
- [S3] All 6 public methods throw `UnsupportedOperationException` instead of returning configured XML factories. Impact: any code that actually exercises XML functionality through this factory will fail at runtime with UnsupportedOperationException rather than working. Marked: yes — class Scaladoc states "XML factories are not supported [on Scala Native] -- this class is a stub that preserves the original API surface and throws to surface any accidental usage."

## Accepted adaptations
- Entire implementation replaced with a throwing stub; Scala Native has no Xerces/SAX/StAX runtime, so the OWASP-hardened factory configuration the original performs is not achievable. Divergence is documented at the class level.
- `INSTANCE` moved to companion object, which is the idiomatic Scala equivalent of a Java `public static final` field.
- Private constructor expressed as `private ()` on the class instead of a Java-style `private DefaultPGXmlFactoryFactory()` body.
