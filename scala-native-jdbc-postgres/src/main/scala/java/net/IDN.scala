/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package java.net

import java.text.Normalizer
import java.text.ParseException

import com.ongres.stringprep.Tables

/** JDK-shaped `java.net.IDN` for Scala Native (missing from javalib).
  *
  * Converts internationalized domain names between Unicode and ASCII (punycode)
  * as RFC 3490 describes: each label is prepared with nameprep (RFC 3491, the
  * RFC 3454 tables of the vendored `com.ongres.stringprep` port plus NFKC from
  * `java.text.Normalizer`) and encoded with punycode (RFC 3492) behind the
  * `xn--` ACE prefix.
  *
  * The observable behaviour follows the JDK: an all-ASCII label is passed
  * through unchanged (no nameprep, so no case folding), the label separators
  * U+002E, U+3002, U+FF0E and U+FF61 all become `.` in the output, a trailing
  * separator is kept, an empty label or a label longer than 63 characters
  * throws `IllegalArgumentException`, and a nameprep failure throws an
  * `IllegalArgumentException` whose cause is the `java.text.ParseException`
  * with the JDK message. `toUnicode` never fails: a label that cannot be
  * converted is returned as it was.
  *
  * Scala Native: NFKC comes from the bundled utf8proc, which implements the
  * current Unicode version, while the JDK normalizes with Unicode 3.2 as RFC
  * 3491 requires. The two differ only for code points that RFC 3454 lists as
  * unassigned (accepted only with `ALLOW_UNASSIGNED`) and for the few
  * normalization corrigenda published after Unicode 3.2.
  */
object IDN {

  /** Flag allowing code points unassigned in Unicode 3.2. */
  final val ALLOW_UNASSIGNED = 0x01

  /** Flag turning on the STD3 ASCII rules (letters, digits and hyphen only, no
    * edge hyphen).
    */
  final val USE_STD3_ASCII_RULES = 0x02

  private final val ACE_PREFIX = "xn--"
  private final val ACE_PREFIX_LENGTH = 4
  private final val MAX_LABEL_LENGTH = 63

  /** Translates a string from Unicode to ASCII Compatible Encoding (ACE), as
    * RFC 3490 defines.
    */
  def toASCII(input: String, flag: Int): String = {
    if (isRootLabel(input)) "."
    else {
      val out = new java.lang.StringBuilder()
      var p = 0
      while (p < input.length) {
        val q = searchDots(input, p)
        out.append(toASCIIInternal(input.substring(p, q), flag))
        if (q != input.length) {
          // has more labels, or keep the trailing dot
          out.append('.')
        }
        p = q + 1
      }
      out.toString
    }
  }

  /** Translates a string from Unicode to ASCII Compatible Encoding (ACE), with
    * no flags.
    */
  def toASCII(input: String): String = toASCII(input, 0)

  /** Translates a string from ASCII Compatible Encoding (ACE) to Unicode, as
    * RFC 3490 defines.
    */
  def toUnicode(input: String, flag: Int): String = {
    if (isRootLabel(input)) "."
    else {
      val out = new java.lang.StringBuilder()
      var p = 0
      while (p < input.length) {
        val q = searchDots(input, p)
        out.append(toUnicodeInternal(input.substring(p, q), flag))
        if (q != input.length) {
          out.append('.')
        }
        p = q + 1
      }
      out.toString
    }
  }

  /** Translates a string from ASCII Compatible Encoding (ACE) to Unicode, with
    * no flags.
    */
  def toUnicode(input: String): String = toUnicode(input, 0)

  // ---------------------------------------------------------------------------------------------
  // ToASCII / ToUnicode on one label (RFC 3490 section 4)

  private def toASCIIInternal(label: String, flag: Int): String = {
    // step 1: are all code points ASCII?
    val isASCII = isAllASCII(label)

    // step 2: nameprep, for non-ASCII labels only
    var dest: String =
      if (!isASCII) {
        try Nameprep.prepare(label, flag)
        catch {
          case e: ParseException => throw new IllegalArgumentException(e)
        }
      } else label

    if (dest.isEmpty) {
      throw new IllegalArgumentException("Empty label is not a legal name")
    }

    // step 3: STD3 ASCII rules
    if ((flag & USE_STD3_ASCII_RULES) != 0) {
      var i = 0
      while (i < dest.length) {
        if (isNonLDHAsciiCodePoint(dest.charAt(i))) {
          throw new IllegalArgumentException(
            "Contains non-LDH ASCII characters"
          )
        }
        i += 1
      }
      if (dest.charAt(0) == '-' || dest.charAt(dest.length - 1) == '-') {
        throw new IllegalArgumentException("Has leading or trailing hyphen")
      }
    }

    // steps 4-7: punycode and the ACE prefix for labels that are still non-ASCII
    if (!isASCII && !isAllASCII(dest)) {
      if (startsWithACEPrefix(dest)) {
        throw new IllegalArgumentException(
          "The input starts with the ACE Prefix"
        )
      }
      val encoded =
        try Punycode.encode(dest)
        catch {
          case e: ParseException => throw new IllegalArgumentException(e)
        }
      dest = ACE_PREFIX + toASCIILower(encoded)
    }

    // step 8: length
    if (dest.length > MAX_LABEL_LENGTH) {
      throw new IllegalArgumentException("The label in the input is too long")
    }
    dest
  }

  private def toUnicodeInternal(label: String, flag: Int): String = {
    // step 1-2: nameprep non-ASCII labels; toUnicode never fails, so a failure returns the input
    val prepared: String | Null =
      if (!isAllASCII(label)) {
        try Nameprep.prepare(label, flag)
        catch { case _: Exception => null }
      } else label

    if (prepared == null) label
    else {
      val dest = prepared.nn
      // step 3: verify the ACE prefix
      if (startsWithACEPrefix(dest)) {
        // steps 4-8: decode, re-encode with toASCII and compare
        try {
          val decoded = Punycode.decode(dest.substring(ACE_PREFIX_LENGTH))
          val toASCIIOut = toASCII(decoded, flag)
          if (toASCIIOut.equalsIgnoreCase(dest)) decoded else label
        } catch { case _: Exception => label }
      } else label
    }
  }

  // ---------------------------------------------------------------------------------------------
  // helpers

  private def isLabelSeparator(c: Char): Boolean =
    c == '.' || c == '。' || c == '．' || c == '｡'

  private def isRootLabel(s: String): Boolean =
    s.length == 1 && isLabelSeparator(s.charAt(0))

  /** Index of the first label separator at or after `start`, or the length of
    * `s`.
    */
  private def searchDots(s: String, start: Int): Int = {
    var i = start
    while (i < s.length && !isLabelSeparator(s.charAt(i))) i += 1
    i
  }

  private def isAllASCII(s: String): Boolean = {
    var i = 0
    var ascii = true
    while (ascii && i < s.length) {
      ascii = s.charAt(i) <= 0x7f
      i += 1
    }
    ascii
  }

  /** Non-LDH ASCII: 0..0x2c, 0x2e..0x2f, 0x3a..0x40, 0x5b..0x60, 0x7b..0x7f. */
  private def isNonLDHAsciiCodePoint(ch: Int): Boolean =
    (0x0000 <= ch && ch <= 0x002c) ||
      (0x002e <= ch && ch <= 0x002f) ||
      (0x003a <= ch && ch <= 0x0040) ||
      (0x005b <= ch && ch <= 0x0060) ||
      (0x007b <= ch && ch <= 0x007f)

  private def startsWithACEPrefix(s: String): Boolean =
    s.length >= ACE_PREFIX_LENGTH && toASCIILower(
      s.substring(0, ACE_PREFIX_LENGTH)
    ) == ACE_PREFIX

  private def toASCIILower(s: String): String = {
    val chars = s.toCharArray
    var i = 0
    while (i < chars.length) {
      val c = chars(i)
      if ('A' <= c && c <= 'Z') chars(i) = (c + ('a' - 'A')).toChar
      i += 1
    }
    new String(chars)
  }

  // ---------------------------------------------------------------------------------------------
  // nameprep (RFC 3491): the stringprep profile used by IDNA

  private object Nameprep {

    private final val UnassignedMessage =
      "An unassigned code point was found in the input "
    private final val ProhibitedMessage =
      "A prohibited code point was found in the input"
    private final val BidiMessage =
      "The input does not conform to the rules for BiDi code points."

    def prepare(src: String, flag: Int): String = {
      val allowUnassigned = (flag & ALLOW_UNASSIGNED) != 0

      // 1. map: B.1 to nothing, B.2 case folding; reject unassigned code points (A.1)
      val mapped = new java.lang.StringBuilder(src.length)
      var i = 0
      while (i < src.length) {
        val cp = src.codePointAt(i)
        i += Character.charCount(cp)
        if (!allowUnassigned && Tables.unassignedCodePoints(cp)) {
          throw new ParseException(UnassignedMessage + src, i)
        }
        if (!Tables.mapToNothing(cp)) {
          val m = Tables.mapWithNfkc(cp)
          var k = 0
          while (k < m.length) {
            mapped.appendCodePoint(m(k))
            k += 1
          }
        }
      }

      // 2. normalize with NFKC
      val normalized = Normalizer.normalize(mapped, Normalizer.Form.NFKC)

      // 3. prohibit C.1.2, C.2.2, C.3 - C.9; 4. check bidi (RFC 3454 section 6)
      var rightToLeft = false
      var leftToRight = false
      var firstIsRAL = false
      var lastIsRAL = false
      var rtlPos = -1
      var ltrPos = -1
      var j = 0
      var first = true
      while (j < normalized.length) {
        val pos = j
        val cp = normalized.codePointAt(j)
        j += Character.charCount(cp)
        if (isProhibited(cp)) {
          throw new ParseException(ProhibitedMessage + normalized, 0)
        }
        val ral = Tables.bidirectionalPropertyRorAL(cp)
        if (ral) {
          rightToLeft = true
          rtlPos = pos
        } else if (Tables.bidirectionalPropertyL(cp)) {
          leftToRight = true
          ltrPos = pos
        }
        if (first) {
          firstIsRAL = ral
          first = false
        }
        lastIsRAL = ral
      }
      if (leftToRight && rightToLeft) {
        throw new ParseException(
          BidiMessage + normalized,
          Math.max(rtlPos, ltrPos)
        )
      }
      if (rightToLeft && !(firstIsRAL && lastIsRAL)) {
        throw new ParseException(
          BidiMessage + normalized,
          Math.max(rtlPos, ltrPos)
        )
      }
      normalized
    }

    private def isProhibited(cp: Int): Boolean =
      Tables.prohibitionNonAsciiSpace(cp) || // C.1.2
        Tables.prohibitionNonAsciiControl(cp) || // C.2.2
        Tables.prohibitionPrivateUse(cp) || // C.3
        Tables.prohibitionNonCharacterCodePoints(cp) || // C.4
        Tables.prohibitionSurrogateCodes(cp) || // C.5
        Tables.prohibitionInappropriatePlainText(cp) || // C.6
        Tables.prohibitionInappropriateCanonicalRepresentation(cp) || // C.7
        Tables.prohibitionChangeDisplayProperties(cp) || // C.8
        Tables.prohibitionTaggingCharacters(cp) // C.9
  }

  // ---------------------------------------------------------------------------------------------
  // punycode (RFC 3492)

  private object Punycode {
    private final val BASE = 36
    private final val TMIN = 1
    private final val TMAX = 26
    private final val SKEW = 38
    private final val DAMP = 700
    private final val INITIAL_BIAS = 72
    private final val INITIAL_N = 0x80
    private final val DELIMITER = '-'

    private def isBasic(c: Int): Boolean = c < 0x80

    private def digitToBasic(digit: Int): Char =
      if (digit < 26) ('a' + digit).toChar else ('0' + (digit - 26)).toChar

    private def basicToDigit(c: Char): Int =
      if (c >= '0' && c <= '9') c - '0' + 26
      else if (c >= 'A' && c <= 'Z') c - 'A'
      else if (c >= 'a' && c <= 'z') c - 'a'
      else -1

    private def adaptBias(
        deltaIn: Int,
        numPoints: Int,
        firstTime: Boolean
    ): Int = {
      var delta = if (firstTime) deltaIn / DAMP else deltaIn / 2
      delta += delta / numPoints
      var k = 0
      while (delta > ((BASE - TMIN) * TMAX) / 2) {
        delta /= BASE - TMIN
        k += BASE
      }
      k + (BASE - TMIN + 1) * delta / (delta + SKEW)
    }

    def encode(src: String): String = {
      // collect code points; an unpaired surrogate cannot be encoded
      val codePoints = new Array[Int](src.length)
      var count = 0
      val out = new java.lang.StringBuilder()
      var j = 0
      while (j < src.length) {
        val c = src.charAt(j)
        if (isBasic(c)) {
          out.append(c)
          codePoints(count) = c
        } else if (!Character.isSurrogate(c)) {
          codePoints(count) = c
        } else if (
          Character.isHighSurrogate(c) && j + 1 < src.length && Character
            .isLowSurrogate(src.charAt(j + 1))
        ) {
          codePoints(count) = Character.toCodePoint(c, src.charAt(j + 1))
          j += 1
        } else {
          throw new ParseException("Illegal char found", -1)
        }
        count += 1
        j += 1
      }

      val basicLength = out.length
      if (basicLength > 0) out.append(DELIMITER)

      var n = INITIAL_N
      var delta = 0
      var bias = INITIAL_BIAS
      var handled = basicLength
      while (handled < count) {
        // the smallest code point >= n
        var m = Int.MaxValue
        var k = 0
        while (k < count) {
          val q = codePoints(k)
          if (q >= n && q < m) m = q
          k += 1
        }
        if (m - n > (Int.MaxValue - delta) / (handled + 1)) {
          throw new IllegalStateException("Internal program error")
        }
        delta += (m - n) * (handled + 1)
        n = m
        k = 0
        while (k < count) {
          val q = codePoints(k)
          if (q < n) delta += 1
          else if (q == n) {
            var qq = delta
            var kk = BASE
            var done = false
            while (!done) {
              val t =
                if (kk <= bias) TMIN
                else if (kk >= bias + TMAX) TMAX
                else kk - bias
              if (qq < t) done = true
              else {
                out.append(digitToBasic(t + (qq - t) % (BASE - t)))
                qq = (qq - t) / (BASE - t)
                kk += BASE
              }
            }
            out.append(digitToBasic(qq))
            bias = adaptBias(delta, handled + 1, handled == basicLength)
            delta = 0
            handled += 1
          }
          k += 1
        }
        delta += 1
        n += 1
      }
      out.toString
    }

    def decode(src: String): String = {
      val srcLength = src.length
      // basic code points: everything before the last delimiter
      var b = srcLength
      var found = false
      while (!found && b > 0) {
        b -= 1
        if (src.charAt(b) == DELIMITER) found = true
      }
      val basicLength = if (found) b else 0
      // the output as code points, so insertion indices count code points as RFC 3492 does
      val cps = new java.util.ArrayList[Integer]()
      var j = 0
      while (j < basicLength) {
        val c = src.charAt(j)
        if (!isBasic(c)) throw new ParseException("Illegal char found", -1)
        cps.add(Integer.valueOf(c.toInt))
        j += 1
      }

      var n = INITIAL_N
      var i = 0
      var bias = INITIAL_BIAS
      var in = if (basicLength > 0) basicLength + 1 else 0
      while (in < srcLength) {
        val oldi = i
        var w = 1
        var k = BASE
        var done = false
        while (!done) {
          if (in >= srcLength)
            throw new ParseException("Illegal char found", -1)
          val digit = basicToDigit(src.charAt(in))
          in += 1
          if (digit < 0) throw new ParseException("Invalid char found", -1)
          if (digit > (Int.MaxValue - i) / w)
            throw new ParseException("Illegal char found", -1)
          i += digit * w
          val t =
            if (k <= bias) TMIN else if (k >= bias + TMAX) TMAX else k - bias
          if (digit < t) done = true
          else {
            if (w > Int.MaxValue / (BASE - t))
              throw new ParseException("Illegal char found", -1)
            w *= BASE - t
            k += BASE
          }
        }
        val outCount = cps.size + 1
        bias = adaptBias(i - oldi, outCount, oldi == 0)
        if (i / outCount > Int.MaxValue - n)
          throw new ParseException("Illegal char found", -1)
        n += i / outCount
        i %= outCount
        if (n > 0x10ffff || (n >= 0xd800 && n <= 0xdfff)) {
          throw new ParseException("Illegal char found", -1)
        }
        cps.add(i, Integer.valueOf(n))
        i += 1
      }
      val res = new java.lang.StringBuilder(cps.size)
      val it = cps.iterator()
      while (it.hasNext) res.appendCodePoint(it.next().intValue)
      res.toString
    }
  }
}
