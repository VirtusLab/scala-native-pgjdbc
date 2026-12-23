// UTF-8 decoder: wrong malformed-input length for truncated 3-/4-byte sequences with an
// Status (2026-12-20): fixed on Scala Native main by #5404 (scala-native#5329), merged after 0.5.13; still reproduces on 0.5.13.
// out-of-range second byte, and for truncated F5..F7 leads
// Upstream: Scala Native javalib 0.5.12 (java/niocharset/UTF_8.scala)
// Expected (JDK): the second byte must be in the lead-specific range (E0: A0..BF, F0: 90..BF,
//   F4: 80..8F) and F5..F7 are invalid leads, so e.g. `E0 80 41` is malformed with length 1,
//   then `80` is malformed with length 1: FFFD FFFD 0041.
// Actual (Native): only `(b & 0xC0) == 0x80` is checked, so `E0 80` is taken as a truncated
//   2-byte prefix: FFFD 0041 (one replacement char instead of two).
//   Complete (non-truncated) overlong / out-of-range sequences still decode like the JDK.
// Run: ./repro.sh   (or: scala-cli run repro.scala / scala-cli run --platform jvm repro.scala)
//> using scala 3.10.1
//> using platform scala-native
//> using nativeVersion 0.5.13
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets.UTF_8

object Repro {
  // input bytes -> what the JDK (17/21/25) decodes them to with REPLACE
  val cases = List(
    // differ on Native
    "E0 80 41" -> "FFFD FFFD 0041",
    "E0 9F 41" -> "FFFD FFFD 0041",
    "F0 80 41" -> "FFFD FFFD 0041",
    "F0 8F 41" -> "FFFD FFFD 0041",
    "F4 90 41" -> "FFFD FFFD 0041",
    "F5 80 41" -> "FFFD FFFD 0041",
    // agree with the JDK
    "E0 A0 41" -> "FFFD 0041",
    "F0 90 41" -> "FFFD 0041",
    "F4 8F 41" -> "FFFD 0041",
    "E2 82 41" -> "FFFD 0041",
    "ED A0 41" -> "FFFD 0041",
    "C0 AF 41" -> "FFFD FFFD 0041",
    "E0 80 80 41" -> "FFFD FFFD FFFD 0041",
    "F0 80 80 80 41" -> "FFFD FFFD FFFD FFFD 0041",
    "F7 80 80 80 41" -> "FFFD FFFD FFFD FFFD 0041"
  )

  def hex(s: String) = s.map(c => f"${c.toInt}%04X").mkString(" ")

  def main(args: Array[String]): Unit =
    for ((in, expected) <- cases) {
      val bytes = in.split(" ").map(Integer.parseInt(_, 16).toByte)
      val viaString = hex(new String(bytes, UTF_8))
      val viaDecoder = hex(UTF_8.decode(ByteBuffer.wrap(bytes)).toString)
      val ok = viaString == expected && viaDecoder == expected
      println(f"${if (ok) "OK: " else "BUG:"} $in%-15s -> $viaString%-25s (decoder: $viaDecoder; JDK: $expected)")
    }
}
