/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.naming.ldap

import java.util.ArrayList
import java.util.Collections
import java.util.Enumeration

import javax.naming.InvalidNameException
import javax.naming.Name

/** JDK-shaped `javax.naming.ldap.LdapName` for Scala Native (missing from
  * javalib).
  *
  * An LDAP distinguished name as RFC 2253 / RFC 4514 defines it, parsed into
  * `Rdn`s. As in the JDK, index 0 is the rightmost RDN of the string form
  * (`getRdns()` of `"CN=a,O=b"` is `[O=b, CN=a]`), `toString` returns the
  * string the name was parsed from while it is unmodified, and equality, hash
  * code and ordering compare the RDNs with case-insensitive types and values.
  */
class LdapName private (
    private var unparsed: String | Null,
    private val rdns: ArrayList[Rdn]
) extends Name {

  /** Parses an RFC 2253 distinguished name; throws `InvalidNameException` if it
    * is not one.
    */
  @throws[InvalidNameException]
  def this(name: String) = this(name, new Rfc2253Parser(name).parseDn())

  /** A name made of `rdns`, index 0 being the rightmost RDN. */
  def this(rdns: java.util.List[Rdn]) = this(null, LdapName.copyRdns(rdns))

  /** The number of RDNs. */
  def size(): Int = rdns.size()

  /** Whether the name has no RDNs. */
  def isEmpty(): Boolean = rdns.isEmpty()

  /** The RDNs as strings, rightmost first. */
  def getAll(): Enumeration[String] = {
    val iter = rdns.iterator()
    new Enumeration[String] {
      def hasMoreElements(): Boolean = iter.hasNext()
      def nextElement(): String = iter.next().toString
    }
  }

  /** The RDN at `posn` (0 is the rightmost) as a string. */
  def get(posn: Int): String = rdns.get(posn).toString

  /** The RDN at `posn` (0 is the rightmost). */
  def getRdn(posn: Int): Rdn = rdns.get(posn)

  /** The RDNs `[0, posn)`. */
  def getPrefix(posn: Int): Name = {
    checkPosn(posn)
    new LdapName(null, new ArrayList[Rdn](rdns.subList(0, posn)))
  }

  /** The RDNs `[posn, size)`. */
  def getSuffix(posn: Int): Name = {
    checkPosn(posn)
    new LdapName(null, new ArrayList[Rdn](rdns.subList(posn, rdns.size())))
  }

  private def checkPosn(posn: Int): Unit = {
    if (posn < 0 || posn > rdns.size()) {
      throw new IndexOutOfBoundsException(
        "Posn: " + posn + ", Size: " + rdns.size()
      )
    }
  }

  /** Whether `n` is a prefix of this name. */
  def startsWith(n: Name): Boolean = {
    if (n == null) false
    else {
      val len = n.size()
      len <= rdns.size() && matches(0, len, n)
    }
  }

  /** Whether `rdns` is a prefix of this name. */
  def startsWith(rdns: java.util.List[Rdn]): Boolean = {
    if (rdns == null) false
    else {
      val len = rdns.size()
      len <= this.rdns.size() && doesListMatch(0, len, rdns)
    }
  }

  /** Whether `n` is a suffix of this name. */
  def endsWith(n: Name): Boolean = {
    if (n == null) false
    else {
      val len = n.size()
      len <= rdns.size() && matches(rdns.size() - len, rdns.size(), n)
    }
  }

  /** Whether `rdns` is a suffix of this name. */
  def endsWith(rdns: java.util.List[Rdn]): Boolean = {
    if (rdns == null) false
    else {
      val len = rdns.size()
      len <= this.rdns.size() && doesListMatch(
        this.rdns.size() - len,
        this.rdns.size(),
        rdns
      )
    }
  }

  private def doesListMatch(
      beg: Int,
      end: Int,
      rdns: java.util.List[Rdn]
  ): Boolean = {
    var i = beg
    var same = true
    while (same && i < end) {
      same = this.rdns.get(i).equals(rdns.get(i - beg))
      i += 1
    }
    same
  }

  /** Whether the RDNs `[beg, end)` equal the components of `n`, parsing them if
    * `n` is not an `LdapName`.
    */
  private def matches(beg: Int, end: Int, n: Name): Boolean = {
    n match {
      case ln: LdapName => doesListMatch(beg, end, ln.rdns)
      case _            =>
        var i = beg
        var same = true
        while (same && i < end) {
          val comp = n.get(i - beg)
          same =
            try rdns.get(i).equals(new Rfc2253Parser(comp).parseRdn())
            catch { case _: InvalidNameException => false }
          i += 1
        }
        same
    }
  }

  /** Appends the components of `suffix` at the left end. */
  @throws[InvalidNameException]
  def addAll(suffix: Name): Name = addAll(size(), suffix)

  /** Appends `suffixRdns` at the left end. */
  def addAll(suffixRdns: java.util.List[Rdn]): Name = addAll(size(), suffixRdns)

  /** Inserts the components of `suffix` at `posn`. */
  @throws[InvalidNameException]
  def addAll(posn: Int, suffix: Name): Name = {
    unparsed = null // no longer valid
    suffix match {
      case ln: LdapName => rdns.addAll(posn, ln.rdns)
      case _            =>
        var pos = posn
        var i = 0
        while (i < suffix.size()) {
          rdns.add(pos, new Rfc2253Parser(suffix.get(i)).parseRdn())
          pos += 1
          i += 1
        }
    }
    this
  }

  /** Inserts `suffixRdns` at `posn`. */
  def addAll(posn: Int, suffixRdns: java.util.List[Rdn]): Name = {
    unparsed = null
    var pos = posn
    var i = 0
    while (i < suffixRdns.size()) {
      val obj: AnyRef = suffixRdns.get(i)
      obj match {
        case rdn: Rdn => rdns.add(pos, rdn)
        case _        =>
          throw new IllegalArgumentException(
            "Entry:" + obj + "  not a valid type;suffix list entries must be of type Rdn"
          )
      }
      pos += 1
      i += 1
    }
    this
  }

  /** Appends an RDN given in string form at the left end. */
  @throws[InvalidNameException]
  def add(comp: String): Name = add(size(), comp)

  /** Appends `comp` at the left end. */
  def add(comp: Rdn): Name = add(size(), comp)

  /** Inserts an RDN given in string form at `posn`. */
  @throws[InvalidNameException]
  def add(posn: Int, comp: String): Name = {
    val rdn = new Rfc2253Parser(comp).parseRdn()
    rdns.add(posn, rdn)
    unparsed = null
    this
  }

  /** Inserts `comp` at `posn`. */
  def add(posn: Int, comp: Rdn): Name = {
    if (comp == null) {
      throw new NullPointerException("Cannot set comp to null")
    }
    rdns.add(posn, comp)
    unparsed = null
    this
  }

  /** Removes the RDN at `posn` and returns it in string form. */
  @throws[InvalidNameException]
  def remove(posn: Int): AnyRef = {
    val obj = rdns.remove(posn)
    unparsed = null
    obj.toString
  }

  /** The RDNs, rightmost first, as an unmodifiable list. */
  def getRdns(): java.util.List[Rdn] = Collections.unmodifiableList(rdns)

  override def clone(): AnyRef =
    new LdapName(unparsed, new ArrayList[Rdn](rdns))

  /** The string the name was parsed from, or the RFC 2253 form built from the
    * RDNs.
    */
  override def toString(): String = {
    val u = unparsed
    if (u != null) u
    else {
      val builder = new java.lang.StringBuilder()
      val size = rdns.size()
      var i = size - 1
      while (i >= 0) {
        if (i < size - 1) builder.append(',')
        builder.append(rdns.get(i))
        i -= 1
      }
      val s = builder.toString
      unparsed = s
      s
    }
  }

  override def equals(obj: Any): Boolean = {
    obj match {
      case that: LdapName =>
        if (this eq that) true
        else if (rdns.size() != that.rdns.size()) false
        else if (
          unparsed != null && unparsed.nn.equalsIgnoreCase(that.unparsed)
        ) true
        else {
          var i = 0
          var same = true
          while (same && i < rdns.size()) {
            same = rdns.get(i).equals(that.rdns.get(i))
            i += 1
          }
          same
        }
      case _ => false
    }
  }

  /** Compares the RDNs from index 0 (the rightmost), then the number of RDNs.
    */
  def compareTo(obj: AnyRef): Int = {
    obj match {
      case that: LdapName =>
        if (this eq that) 0
        else if (
          unparsed != null && unparsed.nn.equalsIgnoreCase(that.unparsed)
        ) 0
        else {
          val minSize = Math.min(rdns.size(), that.rdns.size())
          var i = 0
          var diff = 0
          while (diff == 0 && i < minSize) {
            diff = rdns.get(i).compareTo(that.rdns.get(i))
            i += 1
          }
          if (diff != 0) diff else rdns.size() - that.rdns.size()
        }
      case _ => throw new ClassCastException("The obj is not a LdapName")
    }
  }

  override def hashCode(): Int = {
    var hash = 0
    var i = 0
    while (i < rdns.size()) {
      hash += rdns.get(i).hashCode()
      i += 1
    }
    hash
  }
}

object LdapName {

  private def copyRdns(rdns: java.util.List[Rdn]): ArrayList[Rdn] = {
    val copy = new ArrayList[Rdn](rdns.size())
    var i = 0
    while (i < rdns.size()) {
      val obj: AnyRef = rdns.get(i)
      obj match {
        case rdn: Rdn => copy.add(rdn)
        case _        =>
          throw new IllegalArgumentException(
            "Entry:" + obj + "  not a valid type;list entries must be of type Rdn"
          )
      }
      i += 1
    }
    copy
  }
}
