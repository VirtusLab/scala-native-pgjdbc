/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.text

import AttributedCharacterIterator.Attribute

/** Scala Native: a JDK-shaped `java.text.Format`.
  *
  * Tests only (scala-native-jdbc-test-shims): it shadows scala-java-locales' class of the same name (all of whose
  * members are kept) and adds what code compiled against the JDK links to:
  *   - the public `clone()` the JDK declares (scala-java-locales' class leaves `Object.clone` protected, so
  *     `super.clone()` in a subclass compiled against the JDK fails to link);
  *   - `parseObject(String)` throws `ParseException` when nothing is parsed, as in the JDK.
  */
// TODO: fix upstream when proven correct
@SerialVersionUID(-299282585814624189L)
abstract class Format protected () extends Serializable with Cloneable {
  def format(obj: AnyRef): String = format(obj, new StringBuffer(), new FieldPosition(0)).toString

  def format(obj: AnyRef, toAppendTo: StringBuffer, pos: FieldPosition): StringBuffer

  def formatToCharacterIterator(obj: AnyRef): AttributedCharacterIterator =
    new Format.EmptyAttributedCharacterIterator

  def parseObject(source: String, pos: ParsePosition): AnyRef

  @throws[ParseException]
  def parseObject(source: String): AnyRef = {
    val pos = new ParsePosition(0)
    val result = parseObject(source, pos)
    if (pos.getIndex() == 0)
      throw new ParseException("Format.parseObject(String) failed", pos.getErrorIndex())
    result
  }

  override def clone(): AnyRef =
    try super.clone()
    catch {
      // will never happen
      case e: CloneNotSupportedException => throw new InternalError(e)
    }
}

object Format {
  private class EmptyAttributedCharacterIterator extends AttributedCharacterIterator {
    override def getAttributes(): java.util.Map[Attribute, AnyRef] =
      new java.util.HashMap()

    override def getAttribute(attribute: Attribute): AnyRef = null

    override def getAllAttributeKeys(): java.util.Set[Attribute] =
      new java.util.TreeSet()

    override def getRunLimit(): Int = 0

    override def getRunLimit(attribute: Attribute): Int = 0

    override def getRunLimit(attributes: java.util.Set[? <: Attribute]): Int = 0

    override def getRunStart(): Int = 0

    override def getRunStart(attribute: Attribute): Int = 0

    override def getRunStart(attributes: java.util.Set[? <: Attribute]): Int = 0

    override def next(): Char = 0

    override def setIndex(position: Int): Char = 0

    override def getIndex(): Int = 0

    override def last(): Char = 0

    override def getBeginIndex(): Int = 0

    override def getEndIndex(): Int = 0

    override def current(): Char = 0

    override def previous(): Char = 0

    override def first(): Char = 0
  }

  /** The JDK's package-private `Format.FieldDelegate`, notified of each formatted field. The JDK's
    * `FieldPosition$Delegate` class file refers to it, so the compiler needs it whenever that class file is
    * on the classpath.
    */
  private[text] trait FieldDelegate {

    /** Notified when a particular region of the String is formatted. */
    def formatted(attr: Format.Field, value: AnyRef, start: Int, end: Int, buffer: StringBuffer): Unit

    /** Notified when a particular region of the String is formatted. */
    def formatted(fieldID: Int, attr: Format.Field, value: AnyRef, start: Int, end: Int, buffer: StringBuffer): Unit
  }

  class Field protected (private val name: String) extends AttributedCharacterIterator.Attribute(name) {

    override def toString(): String = s"${getClass.getName}($name)"
  }
}
