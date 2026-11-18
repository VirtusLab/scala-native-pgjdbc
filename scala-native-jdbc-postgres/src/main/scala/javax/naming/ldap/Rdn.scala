/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.naming.ldap

import java.nio.charset.StandardCharsets
import java.util.ArrayList
import java.util.Collections
import java.util.Locale

import javax.naming.InvalidNameException

/** JDK-shaped `javax.naming.ldap.Rdn` for Scala Native (missing from javalib).
  *
  * A relative distinguished name: one or more `type=value` pairs (joined by `+`
  * in the string form). The pairs are kept sorted by type, then value, ignoring
  * case, so `getType` and `getValue` return the first pair in that order, as in
  * the JDK. A value is a `String`, or a `byte[]` when it was written in the
  * `#hex` (BER) form. Equality, hash code and ordering compare types and string
  * values case-insensitively, as the JDK does.
  *
  * Scala Native: the `Rdn(Attributes)` constructor and `toAttributes` are
  * absent, because `javax.naming.directory` is not available.
  */
class Rdn private[ldap] ()
    extends java.io.Serializable
    with Comparable[AnyRef] {

  private val entries: ArrayList[Rdn.RdnEntry] =
    new ArrayList[Rdn.RdnEntry](Rdn.DEFAULT_SIZE)

  /** Parses an RDN in RFC 2253 string form; throws `InvalidNameException` if it
    * is not one.
    */
  @throws[InvalidNameException]
  def this(rdnString: String) = {
    this()
    new Rfc2253Parser(rdnString).parseRdn(this)
  }

  /** A copy of `rdn`. */
  def this(rdn: Rdn) = {
    this()
    entries.addAll(rdn.entries)
  }

  /** An RDN with a single `type=value` pair; `value` is a `String` or a
    * `byte[]`.
    */
  @throws[InvalidNameException]
  def this(`type`: String, value: AnyRef) = {
    this()
    if (value == null) {
      throw new NullPointerException("Cannot set value to null")
    }
    if (`type`.equals("") || Rdn.isEmptyValue(value)) {
      throw new InvalidNameException(
        "type or value cannot be empty, type:" + `type` + " value:" + Rdn
          .valueString(value)
      )
    }
    put(`type`, value)
  }

  private[ldap] def put(`type`: String, value: AnyRef): Rdn = {
    val v = value match {
      case b: Array[Byte] => b.clone()
      case other          => other
    }
    entries.add(new Rdn.RdnEntry(`type`, v))
    this
  }

  private[ldap] def sort(): Unit = {
    if (entries.size() > 1) {
      Collections.sort(entries)
    }
  }

  /** The value of the first pair (a `String`, or a `byte[]` for a `#hex`
    * value).
    */
  def getValue(): AnyRef = entries.get(0).getValue()

  /** The type of the first pair. */
  def getType(): String = entries.get(0).getType()

  /** The RFC 2253 string form, with the value escaped. */
  override def toString(): String = {
    val builder = new java.lang.StringBuilder()
    val size = entries.size()
    if (size > 0) {
      builder.append(entries.get(0))
    }
    var next = 1
    while (next < size) {
      builder.append('+')
      builder.append(entries.get(next))
      next += 1
    }
    builder.toString
  }

  /** Compares the pairs in order: types and values ignoring case, then the
    * number of pairs.
    */
  def compareTo(obj: AnyRef): Int = {
    obj match {
      case that: Rdn =>
        if (this eq that) 0
        else {
          val minSize = Math.min(entries.size(), that.entries.size())
          var i = 0
          var diff = 0
          while (diff == 0 && i < minSize) {
            diff = entries.get(i).compareTo(that.entries.get(i))
            i += 1
          }
          if (diff != 0) diff else entries.size() - that.entries.size()
        }
      case _ => throw new ClassCastException("The obj is not a Rdn")
    }
  }

  override def equals(obj: Any): Boolean = {
    obj match {
      case that: Rdn =>
        if (this eq that) true
        else if (entries.size() != that.entries.size()) false
        else {
          var i = 0
          var same = true
          while (same && i < entries.size()) {
            same = entries.get(i).equals(that.entries.get(i))
            i += 1
          }
          same
        }
      case _ => false
    }
  }

  override def hashCode(): Int = {
    var hash = 0
    var i = 0
    while (i < entries.size()) {
      hash += entries.get(i).hashCode()
      i += 1
    }
    hash
  }

  /** The number of `type=value` pairs. */
  def size(): Int = entries.size()
}

object Rdn {

  private final val DEFAULT_SIZE = 1

  // characters escaped by escapeValue
  private final val escapees = ",=+<>#;\"\\"

  private def isEmptyValue(value: AnyRef): Boolean = value match {
    case s: String      => s.equals("")
    case b: Array[Byte] => b.length == 0
    case _              => false
  }

  /** `String.valueOf` as Java renders an `Object` in string concatenation. */
  private def valueString(value: AnyRef): String = value match {
    case b: Array[Byte] =>
      "[B@" + Integer.toHexString(System.identityHashCode(b))
    case other => String.valueOf(other)
  }

  /** Escapes a value for an RFC 2253 string: a `String` gets backslash escapes,
    * a `byte[]` the `#hex` form.
    */
  def escapeValue(value: AnyRef): String = value match {
    case b: Array[Byte] => escapeBinaryValue(b)
    case s              => escapeStringValue(s.asInstanceOf[String])
  }

  private def escapeStringValue(value: String): String = {
    val chars = value.toCharArray
    val builder = new java.lang.StringBuilder(2 * value.length)

    // leading and trailing whitespace are escaped
    var lead = 0 // index of the first char that is not leading whitespace
    while (lead < chars.length && isWhitespace(chars(lead))) lead += 1
    var trail =
      chars.length - 1 // index of the last char that is not trailing whitespace
    while (trail >= 0 && isWhitespace(chars(trail))) trail -= 1

    var i = 0
    while (i < chars.length) {
      val c = chars(i)
      if (i < lead || i > trail || escapees.indexOf(c.toInt) >= 0) {
        builder.append('\\')
      }
      builder.append(c)
      i += 1
    }
    builder.toString
  }

  private def escapeBinaryValue(value: Array[Byte]): String = {
    val builder = new java.lang.StringBuilder(1 + 2 * value.length)
    builder.append("#")
    var i = 0
    while (i < value.length) {
      val b = value(i)
      builder.append(Character.forDigit(0xf & (b >>> 4), 16))
      builder.append(Character.forDigit(0xf & b, 16))
      i += 1
    }
    builder.toString
  }

  /** Unescapes an RFC 2253 attribute value: a `#hex` value becomes a `byte[]`,
    * anything else a `String` with quotes, backslash escapes and `\XX` UTF-8
    * hex pairs resolved. Throws `IllegalArgumentException` for a malformed
    * value.
    */
  def unescapeValue(value: String): AnyRef = {
    val chars = value.toCharArray
    var beg = 0
    var end = chars.length

    // trim off leading and trailing whitespace
    while (beg < end && isWhitespace(chars(beg))) beg += 1
    while (beg < end && isWhitespace(chars(end - 1))) end -= 1

    // add back the trailing whitespace preceded by a '\' (escaped or not); whether to keep it is
    // decided below
    if (end != chars.length && beg < end && chars(end - 1) == '\\') {
      end += 1
    }
    if (beg >= end) {
      ""
    } else if (chars(beg) == '#') {
      // binary value (e.g. "#CEB1DF80")
      decodeHexPairs(chars, beg + 1, end)
    } else {
      // trim off quotes
      if (chars(beg) == '"' && chars(end - 1) == '"') {
        beg += 1
        end -= 1
      }

      val builder = new java.lang.StringBuilder(Math.max(end - beg, 0))
      var esc = -1 // index of the last escaped character

      var i = beg
      while (i < end) {
        if (chars(i) == '\\' && i + 1 < end) {
          if (!Character.isLetterOrDigit(chars(i + 1))) {
            i += 1 // skip the backslash
            builder.append(chars(i)) // the escaped char
            esc = i
          } else {
            // hex-encoded UTF-8
            val utf8 = getUtf8Octets(chars, i, end)
            if (utf8.length > 0) {
              builder.append(new String(utf8, StandardCharsets.UTF_8))
              i += utf8.length * 3 - 1
            } else {
              throw new IllegalArgumentException(
                "Not a valid attribute string value:" + value + ",improper usage of backslash"
              )
            }
          }
        } else {
          builder.append(chars(i)) // an unescaped char
        }
        i += 1
      }

      // drop the unescaped trailing whitespace added back above together with its '\'
      val len = builder.length
      if (isWhitespace(builder.charAt(len - 1)) && esc != end - 1) {
        builder.setLength(len - 1)
      }
      builder.toString
    }
  }

  /** Decodes the hex pairs in `chars[beg, end)`; throws
    * `IllegalArgumentException` on odd length or a non-hex digit.
    */
  private def decodeHexPairs(
      chars: Array[Char],
      begIn: Int,
      end: Int
  ): Array[Byte] = {
    val bytes = new Array[Byte]((end - begIn) / 2)
    var beg = begIn
    var i = 0
    var ok = true
    while (ok && beg + 1 < end) {
      val hi = Character.digit(chars(beg), 16)
      val lo = Character.digit(chars(beg + 1), 16)
      if (hi < 0 || lo < 0) ok = false
      else {
        bytes(i) = ((hi << 4) + lo).toByte
        beg += 2
        i += 1
      }
    }
    if (beg != end) {
      throw new IllegalArgumentException(
        "Illegal attribute value: " + new String(chars)
      )
    }
    bytes
  }

  /** The bytes of the run of `\XX` hex pairs starting at `chars(begIn)`. */
  private def getUtf8Octets(
      chars: Array[Char],
      begIn: Int,
      end: Int
  ): Array[Byte] = {
    val utf8 = new Array[Byte]((end - begIn) / 3) // enough room
    var len = 0 // index of the first unused byte in utf8
    var beg = begIn
    var ok = true
    while (ok && beg + 2 < end && { val c = chars(beg); beg += 1; c == '\\' }) {
      val hi = Character.digit(chars(beg), 16)
      beg += 1
      val lo = Character.digit(chars(beg), 16)
      beg += 1
      if (hi < 0 || lo < 0) ok = false
      else {
        utf8(len) = ((hi << 4) + lo).toByte
        len += 1
      }
    }
    if (len == utf8.length) utf8
    else java.util.Arrays.copyOf(utf8, len)
  }

  /** Whitespace in RFC 2253 values, as the JDK treats it: space and carriage
    * return.
    */
  private[ldap] def isWhitespace(c: Char): Boolean = c == ' ' || c == '\r'

  /** One `type=value` pair. */
  private[ldap] final class RdnEntry(
      private val tpe: String,
      private val value: AnyRef
  ) extends Comparable[RdnEntry] {

    private var comparable: String | Null = null

    def getType(): String = tpe

    def getValue(): AnyRef = value

    def compareTo(that: RdnEntry): Int = {
      val diff = tpe.compareToIgnoreCase(that.tpe)
      if (diff != 0) diff
      else if (value.equals(that.value)) 0
      else getValueComparable().compareTo(that.getValueComparable())
    }

    override def equals(obj: Any): Boolean = obj match {
      case that: RdnEntry =>
        (this eq that) ||
        (tpe.equalsIgnoreCase(that.tpe) && getValueComparable().equals(
          that.getValueComparable()
        ))
      case _ => false
    }

    override def hashCode(): Int =
      tpe.toUpperCase(Locale.ENGLISH).hashCode() + getValueComparable()
        .hashCode()

    override def toString(): String = tpe + "=" + escapeValue(value)

    private def getValueComparable(): String = {
      if (comparable == null) {
        comparable = value match {
          case b: Array[Byte] => escapeBinaryValue(b)
          case s => s.asInstanceOf[String].toUpperCase(Locale.ENGLISH)
        }
      }
      comparable.nn
    }
  }
}

/** The RFC 2253 parser behind `LdapName(String)` and `Rdn(String)`, as the
  * JDK's package-private `javax.naming.ldap.Rfc2253Parser`.
  */
private[ldap] final class Rfc2253Parser(name: String) {

  private val chars: Array[Char] = name.toCharArray
  private val len: Int = chars.length
  private var cur: Int = 0

  /** The RDNs of a distinguished name, rightmost RDN first. */
  @throws[InvalidNameException]
  def parseDn(): ArrayList[Rdn] = {
    cur = 0
    val rdns = new ArrayList[Rdn](len / 3 + 10)
    if (len != 0) {
      rdns.add(doParse(new Rdn()))
      while (cur < len) {
        if (chars(cur) == ',' || chars(cur) == ';') {
          cur += 1
          rdns.add(0, doParse(new Rdn()))
        } else {
          throw new InvalidNameException("Invalid name: " + name)
        }
      }
    }
    rdns
  }

  @throws[InvalidNameException]
  def parseRdn(): Rdn = parseRdn(new Rdn())

  @throws[InvalidNameException]
  def parseRdn(rdnIn: Rdn): Rdn = {
    val rdn = doParse(rdnIn)
    if (cur < len) {
      throw new InvalidNameException("Invalid RDN: " + name)
    }
    rdn
  }

  private def doParse(rdn: Rdn): Rdn = {
    var more = true
    while (more && cur < len) {
      consumeWhitespace()
      val attrType = parseAttrType()
      consumeWhitespace()
      if (cur >= len || chars(cur) != '=') {
        throw new InvalidNameException("Invalid name: " + name)
      }
      cur += 1 // consume '='
      consumeWhitespace()
      val value = parseAttrValue()
      consumeWhitespace()

      rdn.put(attrType, Rdn.unescapeValue(value))
      if (cur >= len || chars(cur) != '+') {
        more = false
      } else {
        cur += 1 // consume '+'
      }
    }
    rdn.sort()
    rdn
  }

  private def parseAttrType(): String = {
    val beg = cur
    var scanning = true
    while (scanning && cur < len) {
      val c = chars(cur)
      if (Character.isLetterOrDigit(c) || c == '.' || c == '-' || c == ' ')
        cur += 1
      else scanning = false
    }
    // back out any trailing spaces
    while (cur > beg && chars(cur - 1) == ' ') cur -= 1

    if (beg == cur) {
      throw new InvalidNameException("Invalid name: " + name)
    }
    new String(chars, beg, cur - beg)
  }

  private def parseAttrValue(): String = {
    if (cur < len && chars(cur) == '#') parseBinaryAttrValue()
    else if (cur < len && chars(cur) == '"') parseQuotedAttrValue()
    else parseStringAttrValue()
  }

  private def parseBinaryAttrValue(): String = {
    val beg = cur
    cur += 1 // consume '#'
    while (cur < len && Character.isLetterOrDigit(chars(cur))) cur += 1
    new String(chars, beg, cur - beg)
  }

  private def parseQuotedAttrValue(): String = {
    val beg = cur
    cur += 1 // consume '"'
    while (cur < len && chars(cur) != '"') {
      if (chars(cur) == '\\') {
        cur += 1 // consume the backslash, then what follows
      }
      cur += 1
    }
    if (cur >= len) { // no closing quote
      throw new InvalidNameException("Invalid name: " + name)
    }
    cur += 1 // consume the closing quote
    new String(chars, beg, cur - beg)
  }

  private def parseStringAttrValue(): String = {
    val beg = cur
    var esc = -1
    while (cur < len && !atTerminator()) {
      if (chars(cur) == '\\') {
        cur += 1 // consume the backslash, then what follows
        esc = cur
      }
      cur += 1
    }
    if (cur > len) { // a backslash followed by nothing
      throw new InvalidNameException("Invalid name: " + name)
    }

    // trim off (unescaped) trailing whitespace
    var end = cur
    while (end > beg && Rdn.isWhitespace(chars(end - 1)) && esc != end - 1)
      end -= 1
    new String(chars, beg, end - beg)
  }

  private def consumeWhitespace(): Unit = {
    while (cur < len && Rdn.isWhitespace(chars(cur))) cur += 1
  }

  private def atTerminator(): Boolean =
    cur < len && (chars(cur) == ',' || chars(cur) == ';' || chars(cur) == '+')
}
