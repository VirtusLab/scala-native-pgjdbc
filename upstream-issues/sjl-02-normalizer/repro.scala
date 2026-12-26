// scala-java-locales 1.6.0 (Scala Native 0.5.12): java.text.Normalizer diverges from the JDK.
// Status (2026-12-20): not filed; still reproduces on scala-java-locales 1.6.0 (latest) with Scala Native 0.5.13.
//
// locales/NormalizerImpl.scala (1.6.0):
//   :20-27  passes a NUL-terminated C string to utf8proc_NFxx and reads the result back with fromCString,
//           so everything after U+0000 is lost.            JDK: normalize("a\u0000b", NFKC) == "a\u0000b"
//   :37-39  a non-String CharSequence is encoded with CharsetEncoder.encode (action REPORT), so an
//           unpaired surrogate throws MalformedInputException. JDK: returned unchanged.
//   :33     a String goes through toCString (String.getBytes), which silently turns an unpaired
//           surrogate into '?'.                              JDK: returned unchanged.
//   :56     @link("utf8proc"): every program that calls Normalizer needs a system libutf8proc to link.
//
// Run: ./repro.sh   (JVM run; Native link without libutf8proc; Native run against a libutf8proc.a that
//                   repro.sh builds from the Debian utf8proc 2.12.0 source tarball into target/)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.14
//> using dep io.github.cquiroz::scala-java-locales::1.6.0

import java.text.Normalizer
import java.text.Normalizer.Form

def show(s: String): String = s.map(c => if c < 0x20 || c > 0x7e then f"\\u${c.toInt}%04X" else c.toString).mkString

def check(label: String, expected: String)(f: => String): Unit =
  val got = try "\"" + show(f) + "\"" catch case e: Exception => s"threw ${e.getClass.getName}"
  val exp = "\"" + show(expected) + "\""
  if got == exp then println(s"OK: $label = $got")
  else println(s"BUG: $label = $got, JDK gives $exp")

@main def repro(): Unit =
  check("normalize(\"a\\u0000b\", NFKC)", "a\u0000b")(Normalizer.normalize("a\u0000b", Form.NFKC))
  check("normalize(StringBuilder(\"x\\uD800y\"), NFC)", "x\uD800y")(
    Normalizer.normalize(new java.lang.StringBuilder("x\uD800y"), Form.NFC))
  check("normalize(\"x\\uD800y\", NFC)", "x\uD800y")(Normalizer.normalize("x\uD800y", Form.NFC))
  check("normalize(\"\\uFB01\", NFKC) (sanity)", "fi")(Normalizer.normalize("\uFB01", Form.NFKC))
