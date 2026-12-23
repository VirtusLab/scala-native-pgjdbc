// Title: java.util.Formatter does not support date/time conversions (%t / %T)
// Status (2026-12-20): tracked by scala-native#989 (open, not filed by us); still reproduces on 0.5.13.
// Upstream: Scala Native javalib 0.5.12 (Scala 3.10.1)
// JDK: String.format("%tY", millis) formats epoch millis as a year ("1970"), "%tF" as an ISO
//   date, etc. Date/time conversions accept long/Long, Calendar, Date and TemporalAccessor.
// Actual: java/util/FormatterImpl.scala handles only b h s c d o x e f g a; anything else throws
//   java.util.UnknownFormatConversionException: Conversion = 't'.
// Run: ./repro.sh   (runs on Native and on the JVM)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13

@main def run(): Unit =
  val t = java.lang.Long.valueOf(15681600000L) // 1970-07-01T12:00Z
  for fmt <- Seq("%tY", "%tm", "%tF") do
    try println(s"OK: String.format(\"$fmt\", $t) = " + String.format(fmt, t))
    catch case e: Throwable => println(s"BUG: String.format(\"$fmt\", $t) threw $e")
